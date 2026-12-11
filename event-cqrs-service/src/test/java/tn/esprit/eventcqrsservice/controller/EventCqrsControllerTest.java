package tn.esprit.eventcqrsservice.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tn.esprit.eventcqrsservice.dto.EventCqrsRequestDTO;

import java.time.LocalDate;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class EventCqrsControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    @DisplayName("Cycle complet CQRS : Création -> Query -> Mise à jour -> Historique -> Suppression")
    void fullCqrsLifecycle() throws Exception {
        EventCqrsRequestDTO createReq = EventCqrsRequestDTO.builder()
                .titre("Sommet CQRS")
                .description("Event Sourcing avec Axon")
                .dateDebut(LocalDate.now().plusDays(10))
                .dateFin(LocalDate.now().plusDays(12))
                .cout(300f)
                .capacite(100)
                .build();

        MvcResult createResult = mockMvc.perform(post("/cqrs/events")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createReq)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("CREATED"))
                .andReturn();

        JsonNode createdJson = objectMapper.readTree(createResult.getResponse().getContentAsString());
        String id = createdJson.get("id").asText();

        mockMvc.perform(get("/cqrs/events/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.titre").value("Sommet CQRS"))
                .andExpect(jsonPath("$.capacite").value(100));

        EventCqrsRequestDTO updateReq = EventCqrsRequestDTO.builder()
                .titre("Sommet CQRS v2")
                .description("Mise à jour projection")
                .dateDebut(LocalDate.now().plusDays(10))
                .dateFin(LocalDate.now().plusDays(13))
                .cout(350f)
                .capacite(150)
                .build();

        mockMvc.perform(put("/cqrs/events/" + id)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(updateReq)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("UPDATED"));

        mockMvc.perform(get("/cqrs/events/" + id + "/history"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].eventType").value("EventCreatedEvent"))
                .andExpect(jsonPath("$[1].eventType").value("EventUpdatedEvent"));

        mockMvc.perform(delete("/cqrs/events/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELETED"));

        mockMvc.perform(get("/cqrs/events/" + id))
                .andExpect(status().isNotFound());
    }
}
