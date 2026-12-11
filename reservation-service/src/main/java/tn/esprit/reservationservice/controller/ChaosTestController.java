package tn.esprit.reservationservice.controller;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;
import tn.esprit.reservationservice.dto.ChaosTestResultDTO;
import tn.esprit.reservationservice.dto.EventRemoteDTO;
import tn.esprit.reservationservice.service.RealDockerChaosService;
import tn.esprit.reservationservice.service.ResilientEventGateway;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Contrôleur orchestrant les scénarios de défaillances Chaos et les métriques de résilience.
 */
@Slf4j
@RestController
@RequestMapping("/reservations")
@RequiredArgsConstructor
public class ChaosTestController {

    private final ResilientEventGateway resilientEventGateway;
    private final RealDockerChaosService realDockerChaosService;
    private final RestTemplate restTemplate = new RestTemplate();

    @Autowired(required = false)
    private DiscoveryClient discoveryClient;

    @Autowired(required = false)
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @GetMapping("/chaos/bad-url")
    public ChaosTestResultDTO testBadUrl() {
        return runScenario("BAD_URL", 1, false);
    }

    @GetMapping("/chaos/test/{scenario}")
    public ChaosTestResultDTO testScenario(
            @PathVariable("scenario") String scenario,
            @RequestParam(value = "eventId", defaultValue = "1") Integer eventId,
            @RequestParam(value = "applyChaos", defaultValue = "true") boolean applyChaos) {
        return runScenario(scenario, eventId, applyChaos);
    }

    @PostMapping("/chaos/real/{scenario}")
    public ChaosTestResultDTO testRealScenario(
            @PathVariable("scenario") String scenario,
            @RequestParam(value = "eventId", defaultValue = "1") Integer eventId) {
        RealDockerChaosService.Restoration restoration =
                realDockerChaosService.begin(scenario);
        try {
            return runScenario(scenario, eventId, false);
        } finally {
            restoration.restore();
        }
    }

    @PostMapping("/chaos/mode")
    public Map<String, Object> broadcastChaosMode(@RequestBody Map<String, Object> payload) {
        int updated = applyChaosModeToAllInstances(payload);
        Map<String, Object> res = new LinkedHashMap<>(payload);
        res.put("instancesUpdated", updated);
        return res;
    }

    @PostMapping("/resilience/reset")
    public Map<String, Object> resetCircuitBreaker() {
        if (circuitBreakerRegistry != null) {
            circuitBreakerRegistry.circuitBreaker("eventService").reset();
        }
        return Map.of(
                "status", "OK",
                "circuitBreaker", "eventService",
                "state", resilientEventGateway.getCircuitBreakerState()
        );
    }

    private ChaosTestResultDTO runScenario(String rawScenario, Integer eventId, boolean applyChaos) {
        String scenario = rawScenario.toUpperCase(Locale.ROOT);
        String cbBefore = resilientEventGateway.getCircuitBreakerState();

        if (applyChaos && !scenario.equals("BAD_URL") && !scenario.equals("NETWORK") && !scenario.equals("CURRENT")) {
            String chaosType = mapScenarioToChaosType(scenario);
            if (chaosType != null) {
                Map<String, Object> body = new LinkedHashMap<>();
                body.put("type", chaosType);
                body.put("latencyMs", 6000);
                body.put("errorRate", 1.0);
                applyChaosModeToAllInstances(body);
            }
        }

        resilientEventGateway.resetAttempts();
        long start = System.currentTimeMillis();
        EventRemoteDTO result;
        try {
            if (scenario.equals("BAD_URL") || scenario.equals("NETWORK")) {
                result = resilientEventGateway.fetchFromBadUrlWithResilience();
            } else {
                result = resilientEventGateway.fetchEventWithResilience(eventId);
            }
        } catch (Exception ex) {
            result = resilientEventGateway.fetchEventFallback(eventId, ex);
        }
        long durationMs = System.currentTimeMillis() - start;
        int attempts = resilientEventGateway.getAndClearAttempts();
        String cbAfter = resilientEventGateway.getCircuitBreakerState();

        boolean fallbackUsed = result != null && result.isFallback();
        return ChaosTestResultDTO.builder()
                .scenario(scenario)
                .httpStatus(fallbackUsed ? 503 : 200)
                .status(fallbackUsed ? "FALLBACK" : "SUCCESS")
                .fallbackUsed(fallbackUsed)
                .message(fallbackUsed
                        ? result.getFallbackMessage()
                        : "Appel réussi vers event-service")
                .result(result)
                .attempts(attempts)
                .circuitBreakerBefore(cbBefore)
                .circuitBreakerAfter(cbAfter)
                .durationMs(durationMs)
                .instanceId(result != null ? result.getInstanceId() : null)
                .port(result != null ? result.getPort() : null)
                .build();
    }

    private String mapScenarioToChaosType(String scenario) {
        return switch (scenario) {
            case "NONE", "SUCCESS", "NORMAL" -> "NONE";
            case "ERROR", "AVAILABILITY" -> "ERROR";
            case "LATENCY", "TIMEOUT" -> "LATENCY";
            case "CORRUPT", "INVALID" -> "CORRUPT";
            case "DB_DOWN", "DEPENDENCY" -> "DB_DOWN";
            default -> null;
        };
    }

    private int applyChaosModeToAllInstances(Map<String, Object> payload) {
        if (discoveryClient == null) {
            return 0;
        }
        int count = 0;
        try {
            List<ServiceInstance> instances = discoveryClient.getInstances("event-service");
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-Chaos-Propagated", "true");
            HttpEntity<Map<String, Object>> entity = new HttpEntity<>(payload, headers);
            for (ServiceInstance instance : instances) {
                try {
                    restTemplate.postForEntity(instance.getUri() + "/chaos/mode", entity, Map.class);
                    count++;
                } catch (Exception ex) {
                    log.debug("Echec mise à jour chaos sur {}: {}", instance.getUri(), ex.getMessage());
                }
            }
        } catch (Exception ex) {
            log.debug("Découverte event-service indisponible: {}", ex.getMessage());
        }
        return count;
    }
}
