package tn.esprit.apigateway;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.test.web.reactive.server.WebTestClient;

import java.nio.charset.StandardCharsets;
import java.util.Base64;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT, properties = {
        "spring.cloud.config.enabled=false",
        "eureka.client.enabled=false",
        "app.security.username=test-user",
        "app.security.password=test-password"
})
class ApiGatewayApplicationTests {

    @Autowired
    private WebTestClient webTestClient;

    @Test
    void protectedGatewayEndpointRequiresAuthentication() {
        webTestClient.get()
                .uri("/api/gateway/services")
                .exchange()
                .expectStatus().isUnauthorized();
    }

    @Test
    void protectedGatewayEndpointAcceptsConfiguredCredentials() {
        String credentials = Base64.getEncoder().encodeToString(
                "test-user:test-password".getBytes(StandardCharsets.UTF_8));

        webTestClient.get()
                .uri("/api/gateway/services")
                .header(HttpHeaders.AUTHORIZATION, "Basic " + credentials)
                .exchange()
                .expectStatus().isOk();
    }

    @Test
    void frontendPreflightIsAllowedWithoutAuthentication() {
        webTestClient.options()
                .uri("/api/gateway/services")
                .header(HttpHeaders.ORIGIN, "http://127.0.0.1:5173")
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, HttpMethod.GET.name())
                .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, HttpHeaders.AUTHORIZATION)
                .exchange()
                .expectStatus().isOk()
                .expectHeader().valueEquals(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://127.0.0.1:5173");
    }
}
