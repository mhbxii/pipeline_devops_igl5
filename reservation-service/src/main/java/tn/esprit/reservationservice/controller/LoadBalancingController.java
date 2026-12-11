package tn.esprit.reservationservice.controller;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tn.esprit.reservationservice.client.EventServiceClient;
import tn.esprit.reservationservice.dto.EventRemoteDTO;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Endpoint de test du Load Balancing côté client (Spring Cloud LoadBalancer round-robin).
 */
@Slf4j
@RestController
@RequestMapping("/reservations")
@RequiredArgsConstructor
public class LoadBalancingController {

    private final EventServiceClient eventServiceClient;

    @GetMapping("/lb-test")
    public Map<String, Object> testLoadBalancing(
            @RequestParam(value = "calls", defaultValue = "10") int calls,
            @RequestParam(value = "eventId", defaultValue = "1") int eventId) {

        int safeCalls = Math.max(1, Math.min(calls, 100));
        Map<String, Integer> distribution = new LinkedHashMap<>();
        List<Map<String, Object>> callDetails = new ArrayList<>();
        int successCount = 0;
        int failureCount = 0;

        for (int i = 1; i <= safeCalls; i++) {
            long start = System.currentTimeMillis();
            Map<String, Object> detail = new LinkedHashMap<>();
            detail.put("callNumber", i);
            try {
                EventRemoteDTO event = eventServiceClient.getEventById(eventId);
                long duration = System.currentTimeMillis() - start;
                String instanceId = (event != null && event.getInstanceId() != null)
                        ? event.getInstanceId()
                        : "event-service:" + (event != null && event.getPort() != null ? event.getPort() : "unknown");
                Integer port = event != null ? event.getPort() : null;

                distribution.merge(instanceId, 1, Integer::sum);
                detail.put("instanceId", instanceId);
                detail.put("port", port);
                detail.put("status", "OK");
                detail.put("durationMs", duration);
                successCount++;
            } catch (Exception ex) {
                long duration = System.currentTimeMillis() - start;
                detail.put("instanceId", "UNAVAILABLE");
                detail.put("port", null);
                detail.put("status", "ERROR");
                detail.put("error", ex.getMessage());
                detail.put("durationMs", duration);
                distribution.merge("UNAVAILABLE", 1, Integer::sum);
                failureCount++;
            }
            callDetails.add(detail);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("totalCalls", safeCalls);
        response.put("successfulCalls", successCount);
        response.put("failedCalls", failureCount);
        response.put("distribution", distribution);
        response.put("calls", callDetails);
        return response;
    }
}
