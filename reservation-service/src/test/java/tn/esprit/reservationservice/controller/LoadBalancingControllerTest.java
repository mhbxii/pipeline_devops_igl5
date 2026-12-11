package tn.esprit.reservationservice.controller;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import tn.esprit.reservationservice.client.EventServiceClient;
import tn.esprit.reservationservice.dto.EventRemoteDTO;

import java.util.concurrent.atomic.AtomicInteger;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class LoadBalancingControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private EventServiceClient eventServiceClient;

    @Test
    @DisplayName("GET /reservations/lb-test?calls=10 agrège la répartition par instance")
    void lbTestReturnsDistribution() throws Exception {
        AtomicInteger counter = new AtomicInteger(0);
        when(eventServiceClient.getEventById(1)).thenAnswer(inv -> {
            int n = counter.getAndIncrement();
            int port = (n % 2 == 0) ? 8081 : 8082;
            return EventRemoteDTO.builder()
                    .idEvent(1)
                    .titre("Event LB")
                    .instanceId("event-service:" + port)
                    .port(port)
                    .build();
        });

        mockMvc.perform(get("/reservations/lb-test").param("calls", "10"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalCalls").value(10))
                .andExpect(jsonPath("$.successfulCalls").value(10))
                .andExpect(jsonPath("$.distribution['event-service:8081']").value(5))
                .andExpect(jsonPath("$.distribution['event-service:8082']").value(5))
                .andExpect(jsonPath("$.calls.length()").value(10));
    }
}
