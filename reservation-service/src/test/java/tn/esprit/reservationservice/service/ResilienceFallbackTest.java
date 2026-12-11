package tn.esprit.reservationservice.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import io.github.resilience4j.ratelimiter.RateLimiter;
import io.github.resilience4j.ratelimiter.RateLimiterConfig;
import io.github.resilience4j.ratelimiter.RateLimiterRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tn.esprit.reservationservice.client.EventServiceClient;
import tn.esprit.reservationservice.dto.EventRemoteDTO;
import tn.esprit.reservationservice.dto.ReservationRequestDTO;

import java.time.Duration;
import java.time.LocalDate;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ResilienceFallbackTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @Autowired
    private RateLimiterRegistry rateLimiterRegistry;

    @MockBean
    private EventServiceClient eventServiceClient;

    @BeforeEach
    void resetResilience() {
        circuitBreakerRegistry.circuitBreaker("eventService").reset();
        RateLimiterConfig config = RateLimiterConfig.custom()
                .limitForPeriod(5)
                .limitRefreshPeriod(Duration.ofSeconds(1))
                .timeoutDuration(Duration.ZERO)
                .build();
        rateLimiterRegistry.replace("eventService",
                RateLimiter.of("eventService", config));
    }

    @Test
    @DisplayName("Retry (3 tentatives) puis Fallback dégradé quand event-service échoue")
    void retryAndFallbackWhenEventServiceDown() throws Exception {
        when(eventServiceClient.getEventById(1))
                .thenThrow(new RuntimeException("503 Service Unavailable"));

        ReservationRequestDTO request = ReservationRequestDTO.builder()
                .eventId(1)
                .participantNom("Test")
                .participantPrenom("Fallback")
                .participantEmail("fallback@esprit.tn")
                .nombrePlaces(1)
                .build();

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FALLBACK"))
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.statut").value("DEGRADEE_FALLBACK"));

        verify(eventServiceClient, times(3)).getEventById(1);
    }

    @Test
    @DisplayName("RateLimiter limite à 5 requêtes/s et retourne 429 FALLBACK au-delà")
    void rateLimiterReturns429AfterLimit() throws Exception {
        Thread.sleep(1100); // Assure le rechargement complet de la fenêtre 1s
        when(eventServiceClient.getEventById(1)).thenReturn(EventRemoteDTO.builder()
                .idEvent(1)
                .titre("Event OK")
                .description("Event OK")
                .dateDebut(LocalDate.now().plusDays(1))
                .dateFin(LocalDate.now().plusDays(2))
                .cout(50f)
                .capacite(100)
                .build());

        for (int i = 0; i < 5; i++) {
            mockMvc.perform(get("/reservations/rate-limit-test"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.status").value("OK"));
        }

        mockMvc.perform(get("/reservations/rate-limit-test"))
                .andExpect(status().isTooManyRequests())
                .andExpect(jsonPath("$.status").value("FALLBACK"))
                .andExpect(jsonPath("$.fallbackUsed").value(true));
    }
}
