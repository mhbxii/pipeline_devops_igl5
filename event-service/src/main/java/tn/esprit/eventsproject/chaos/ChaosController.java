package tn.esprit.eventsproject.chaos;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.client.RestTemplate;

import java.util.List;

/**
 * Contrôleur de simulation de défaillances (activé via chaos.enabled=true).
 */
@Slf4j
@RestController
@RequestMapping("/chaos")
@ConditionalOnProperty(name = "chaos.enabled", havingValue = "true", matchIfMissing = true)
public class ChaosController {

    private final ChaosState chaosState;
    private final RestTemplate restTemplate = new RestTemplate();

    @Autowired(required = false)
    private DiscoveryClient discoveryClient;

    @Autowired(required = false)
    private Environment environment;

    @Value("${spring.application.name:event-service}")
    private String serviceName = "event-service";

    public ChaosController(ChaosState chaosState) {
        this.chaosState = chaosState;
    }

    @PostMapping("/mode")
    public ChaosModeDTO setChaosMode(
            @RequestBody ChaosModeDTO request,
            @RequestHeader(value = "X-Chaos-Propagated", required = false) String propagated) {
        ChaosModeDTO updated = chaosState.updateMode(request);
        enrichMetadata(updated);
        log.warn("Mode Chaos mis à jour sur {}: type={}, latencyMs={}, errorRate={}",
                updated.getInstanceId(), updated.getType(), updated.getLatencyMs(), updated.getErrorRate());

        // Propage le mode chaos aux autres instances (ex: 8081 <-> 8082) pour cohérence sous LoadBalancer
        if (!"true".equalsIgnoreCase(propagated) && discoveryClient != null) {
            propagateToSiblings(request, updated.getPort());
        }
        return updated;
    }

    @GetMapping("/mode")
    public ChaosModeDTO getChaosMode() {
        ChaosModeDTO mode = chaosState.getMode();
        ChaosModeDTO copy = ChaosModeDTO.builder()
                .type(mode.getType())
                .latencyMs(mode.getLatencyMs())
                .errorRate(mode.getErrorRate())
                .build();
        enrichMetadata(copy);
        return copy;
    }

    private void propagateToSiblings(ChaosModeDTO request, Integer currentPort) {
        try {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceName);
            HttpHeaders headers = new HttpHeaders();
            headers.setContentType(MediaType.APPLICATION_JSON);
            headers.set("X-Chaos-Propagated", "true");
            HttpEntity<ChaosModeDTO> entity = new HttpEntity<>(request, headers);

            for (ServiceInstance instance : instances) {
                if (currentPort != null && instance.getPort() == currentPort) {
                    continue;
                }
                String url = instance.getUri() + "/chaos/mode";
                try {
                    restTemplate.postForEntity(url, entity, ChaosModeDTO.class);
                } catch (Exception ex) {
                    log.debug("Impossible de propager le mode chaos vers {}: {}", url, ex.getMessage());
                }
            }
        } catch (Exception ex) {
            log.debug("Erreur propagation chaos: {}", ex.getMessage());
        }
    }

    private void enrichMetadata(ChaosModeDTO dto) {
        int port = resolvePort();
        String instanceId = environment != null
                ? environment.getProperty("eureka.instance.instance-id", serviceName + ":" + port)
                : serviceName + ":" + port;
        dto.setPort(port);
        dto.setInstanceId(instanceId);
    }

    private int resolvePort() {
        if (environment == null) {
            return 8081;
        }
        try {
            return Integer.parseInt(environment.getProperty("local.server.port",
                    environment.getProperty("server.port", "8081")));
        } catch (NumberFormatException e) {
            return 8081;
        }
    }
}
