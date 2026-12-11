package tn.esprit.eventsproject.chaos;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.env.Environment;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import tn.esprit.eventsproject.dto.EventDTO;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

/**
 * Intercepteur appliquant le mode Chaos actif sur GET /events/**.
 */
@Slf4j
@Component
@RequiredArgsConstructor
@ConditionalOnProperty(name = "chaos.enabled", havingValue = "true", matchIfMissing = true)
public class ChaosInterceptor implements HandlerInterceptor {

    private final ChaosState chaosState;
    private final ObjectMapper objectMapper;

    @Autowired(required = false)
    private Environment environment;

    @Value("${spring.application.name:event-service}")
    private String serviceName = "event-service";

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        if (!"GET".equalsIgnoreCase(request.getMethod())) {
            return true;
        }
        String uri = request.getRequestURI();
        if (uri.equals("/events/rate-limit-test")) {
            return true;
        }

        ChaosModeDTO mode = chaosState.getMode();
        if (mode.getType() == ChaosType.NONE) {
            return true;
        }
        if (ThreadLocalRandom.current().nextDouble() > mode.getErrorRate()) {
            return true;
        }

        log.warn("Chaos [{}] déclenché sur {} {}", mode.getType(), request.getMethod(), uri);

        switch (mode.getType()) {
            case ERROR -> {
                response.setStatus(HttpServletResponse.SC_SERVICE_UNAVAILABLE);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                response.getWriter().write(objectMapper.writeValueAsString(Map.of(
                        "status", "CHAOS_ERROR",
                        "message", "Défaillance simulée : HTTP 503 Service Unavailable",
                        "instanceId", resolveInstanceId()
                )));
                return false;
            }
            case LATENCY -> {
                Thread.sleep(mode.getLatencyMs());
                return true;
            }
            case CORRUPT -> {
                int port = resolvePort();
                EventDTO corruptEvent = EventDTO.builder()
                        .idEvent(1)
                        .titre(null)
                        .description(null)
                        .dateDebut(LocalDate.now().minusDays(30))
                        .dateFin(LocalDate.now().minusDays(20))
                        .capacite(-10)
                        .cout(-50.0f)
                        .instanceId(resolveInstanceId())
                        .port(port)
                        .build();
                response.setStatus(HttpServletResponse.SC_OK);
                response.setContentType(MediaType.APPLICATION_JSON_VALUE);
                boolean isListEndpoint = uri.equals("/events") || uri.equals("/events/") || uri.endsWith("/getAllEvents");
                Object payload = isListEndpoint ? List.of(corruptEvent) : corruptEvent;
                response.getWriter().write(objectMapper.writeValueAsString(payload));
                return false;
            }
            case DB_DOWN -> throw new DataAccessResourceFailureException(
                    "Défaillance simulée : connexion MySQL perdue (DB_DOWN)");
            default -> {
                return true;
            }
        }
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

    private String resolveInstanceId() {
        int port = resolvePort();
        return environment != null
                ? environment.getProperty("eureka.instance.instance-id", serviceName + ":" + port)
                : serviceName + ":" + port;
    }
}
