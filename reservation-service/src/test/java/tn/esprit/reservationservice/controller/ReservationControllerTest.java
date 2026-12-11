package tn.esprit.reservationservice.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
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

import java.time.LocalDate;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ReservationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @MockBean
    private EventServiceClient eventServiceClient;

    @Test
    @DisplayName("POST /reservations crée une réservation en interrogeant event-service via Feign")
    void createAndGetReservationIntegration() throws Exception {
        EventRemoteDTO remote = EventRemoteDTO.builder()
                .idEvent(1)
                .titre("DevOps Summit")
                .description("DevOps Summit")
                .dateDebut(LocalDate.now().plusDays(5))
                .dateFin(LocalDate.now().plusDays(6))
                .cout(120f)
                .capacite(50)
                .instanceId("event-service:8081")
                .port(8081)
                .build();

        when(eventServiceClient.getEventById(1)).thenReturn(remote);

        ReservationRequestDTO request = ReservationRequestDTO.builder()
                .eventId(1)
                .participantNom("Mansour")
                .participantPrenom("Ines")
                .participantEmail("ines@esprit.tn")
                .nombrePlaces(2)
                .build();

        mockMvc.perform(post("/reservations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(request)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.eventTitle").value("DevOps Summit"))
                .andExpect(jsonPath("$.montantTotal").value(240.0))
                .andExpect(jsonPath("$.eventPort").value(8081));

        mockMvc.perform(get("/reservations"))
                .andExpect(status().isOk());
    }

    @Test
    @DisplayName("GET /reservations/9999 retourne une erreur JSON uniforme 404")
    void getMissingReservationReturnsUniform404() throws Exception {
        mockMvc.perform(get("/reservations/9999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").exists());
    }
}
