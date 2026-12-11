package tn.esprit.reservationservice.controller;

import io.github.resilience4j.circuitbreaker.CircuitBreakerRegistry;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tn.esprit.reservationservice.client.BadUrlClient;
import tn.esprit.reservationservice.client.EventServiceClient;
import tn.esprit.reservationservice.dto.EventRemoteDTO;

import java.time.LocalDate;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChaosTestControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private CircuitBreakerRegistry circuitBreakerRegistry;

    @MockBean
    private EventServiceClient eventServiceClient;

    @MockBean
    private BadUrlClient badUrlClient;

    @BeforeEach
    void setUp() {
        circuitBreakerRegistry.circuitBreaker("eventService").reset();
    }

    @Test
    @DisplayName("GET /reservations/chaos/bad-url déclenche Retry (3 tentatives) puis Fallback")
    void badUrlTriggersRetryAndFallback() throws Exception {
        when(badUrlClient.getEventFromBadUrl()).thenThrow(new RuntimeException("Connection refused"));

        mockMvc.perform(get("/reservations/chaos/bad-url"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenario").value("BAD_URL"))
                .andExpect(jsonPath("$.status").value("FALLBACK"))
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.attempts").value(3));

        verify(badUrlClient, times(3)).getEventFromBadUrl();
    }

    @Test
    @DisplayName("GET /reservations/chaos/test/CORRUPT rejette la réponse invalide et déclenche Fallback")
    void corruptDataTriggersValidationRetryAndFallback() throws Exception {
        EventRemoteDTO corrupt = EventRemoteDTO.builder()
                .idEvent(1)
                .titre(null)
                .description(null)
                .dateDebut(LocalDate.now().minusDays(10))
                .dateFin(LocalDate.now().minusDays(5))
                .capacite(-5)
                .build();
        when(eventServiceClient.getEventById(1)).thenReturn(corrupt);

        mockMvc.perform(get("/reservations/chaos/test/CORRUPT").param("applyChaos", "false"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.scenario").value("CORRUPT"))
                .andExpect(jsonPath("$.status").value("FALLBACK"))
                .andExpect(jsonPath("$.fallbackUsed").value(true))
                .andExpect(jsonPath("$.attempts").value(3));
    }
}
