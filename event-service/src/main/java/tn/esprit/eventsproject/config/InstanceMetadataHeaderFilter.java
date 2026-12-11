package tn.esprit.eventsproject.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

/**
 * Ajoute les en-têtes HTTP X-Instance-Id et X-Instance-Port sur chaque réponse d'event-service.
 */
@Component
public class InstanceMetadataHeaderFilter extends OncePerRequestFilter {

    @Autowired(required = false)
    private Environment environment;

    @Value("${spring.application.name:event-service}")
    private String applicationName = "event-service";

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        String port = environment != null
                ? environment.getProperty("local.server.port", environment.getProperty("server.port", "8081"))
                : "8081";
        String instanceId = environment != null
                ? environment.getProperty("eureka.instance.instance-id", applicationName + ":" + port)
                : applicationName + ":" + port;
        response.setHeader("X-Instance-Id", instanceId);
        response.setHeader("X-Instance-Port", port);
        filterChain.doFilter(request, response);
    }
}
