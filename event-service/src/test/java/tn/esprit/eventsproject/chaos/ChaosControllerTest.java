package tn.esprit.eventsproject.chaos;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChaosControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @AfterEach
    void resetMode() throws Exception {
        ChaosModeDTO reset = ChaosModeDTO.builder().type(ChaosType.NONE).build();
        mockMvc.perform(post("/chaos/mode")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(reset)));
    }

    @Test
    @DisplayName("Mode ERROR renvoie HTTP 503 sur GET /events")
    void chaosErrorReturns503() throws Exception {
        ChaosModeDTO mode = ChaosModeDTO.builder().type(ChaosType.ERROR).errorRate(1.0).build();
        mockMvc.perform(post("/chaos/mode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mode)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.type").value("ERROR"));

        mockMvc.perform(get("/events"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value("CHAOS_ERROR"));
    }

    @Test
    @DisplayName("Mode CORRUPT renvoie des données invalides (capacité négative, titre null)")
    void chaosCorruptReturnsInvalidData() throws Exception {
        ChaosModeDTO mode = ChaosModeDTO.builder().type(ChaosType.CORRUPT).errorRate(1.0).build();
        mockMvc.perform(post("/chaos/mode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mode)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/events/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.capacite").value(-10))
                .andExpect(jsonPath("$.titre").doesNotExist());
    }

    @Test
    @DisplayName("Mode DB_DOWN lève DataAccessResourceFailureException (HTTP 503)")
    void chaosDbDownReturns503() throws Exception {
        ChaosModeDTO mode = ChaosModeDTO.builder().type(ChaosType.DB_DOWN).errorRate(1.0).build();
        mockMvc.perform(post("/chaos/mode")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(mode)))
                .andExpect(status().isOk());

        mockMvc.perform(get("/events/1"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503));
    }
}
