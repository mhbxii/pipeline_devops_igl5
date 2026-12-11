package tn.esprit.apigateway;

import org.springframework.cloud.client.ServiceInstance;
import org.springframework.cloud.client.discovery.DiscoveryClient;
import org.springframework.web.bind.annotation.CrossOrigin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import reactor.core.publisher.Mono;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Expose l'état des services découverts via Eureka pour le tableau de bord frontend.
 */
@CrossOrigin(origins = {"http://localhost:5173", "http://127.0.0.1:5173"})
@RestController
@RequestMapping("/api/gateway")
public class GatewayDiscoveryController {

    private final DiscoveryClient discoveryClient;

    public GatewayDiscoveryController(DiscoveryClient discoveryClient) {
        this.discoveryClient = discoveryClient;
    }

    @GetMapping("/services")
    public Mono<Map<String, Object>> getServices() {
        List<String> services = discoveryClient.getServices();
        Map<String, List<Map<String, Object>>> details = new LinkedHashMap<>();

        for (String serviceId : services) {
            List<ServiceInstance> instances = discoveryClient.getInstances(serviceId);
            List<Map<String, Object>> instanceInfos = instances.stream()
                    .map(instance -> {
                        Map<String, Object> info = new LinkedHashMap<>();
                        info.put("instanceId", instance.getInstanceId());
                        info.put("host", instance.getHost());
                        info.put("port", instance.getPort());
                        info.put("uri", instance.getUri().toString());
                        return info;
                    })
                    .toList();
            details.put(serviceId, instanceInfos);
        }

        Map<String, Object> response = new LinkedHashMap<>();
        response.put("serviceCount", services.size());
        response.put("services", details);
        return Mono.just(response);
    }
}
