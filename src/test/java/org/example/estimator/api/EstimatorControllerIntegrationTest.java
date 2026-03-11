package org.example.estimator.api;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
class EstimatorControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void joinNormalizesRoomNameAndReturnsCanonicalRoomId() throws Exception {
        mockMvc.perform(post("/api/rooms/{roomId}/join", "Team Alpha!!")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"alice\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state.roomId").value("team-alpha"));
    }

    @Test
    void operationsInDifferentRoomsStayIsolated() throws Exception {
        String alphaParticipant = joinAndExtractParticipantId("Team Alpha", "alice");
        String betaParticipant = joinAndExtractParticipantId("Team Beta", "bob");

        mockMvc.perform(post("/api/rooms/{roomId}/tasks", "Team Alpha")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"participantId\":\"" + alphaParticipant + "\",\"title\":\"A\",\"description\":\"alpha\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value("team-alpha"));

        mockMvc.perform(post("/api/rooms/{roomId}/tasks", "Team Beta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"participantId\":\"" + betaParticipant + "\",\"title\":\"B\",\"description\":\"beta\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roomId").value("team-beta"));

        MvcResult alphaState = mockMvc.perform(post("/api/rooms/{roomId}/vote", "Team Alpha")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"participantId\":\"" + alphaParticipant + "\",\"value\":\"5\"}"))
                .andExpect(status().isOk())
                .andReturn();

        MvcResult betaState = mockMvc.perform(post("/api/rooms/{roomId}/vote", "Team Beta")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"participantId\":\"" + betaParticipant + "\",\"value\":\"13\"}"))
                .andExpect(status().isOk())
                .andReturn();

        JsonNode alphaJson = objectMapper.readTree(alphaState.getResponse().getContentAsString());
        JsonNode betaJson = objectMapper.readTree(betaState.getResponse().getContentAsString());

        assertThat(alphaJson.path("roomId").asText()).isEqualTo("team-alpha");
        assertThat(betaJson.path("roomId").asText()).isEqualTo("team-beta");
        assertThat(alphaJson.path("participants").size()).isEqualTo(1);
        assertThat(betaJson.path("participants").size()).isEqualTo(1);
    }

    private String joinAndExtractParticipantId(String roomId, String nickname) throws Exception {
        MvcResult result = mockMvc.perform(post("/api/rooms/{roomId}/join", roomId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"nickname\":\"" + nickname + "\"}"))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.path("participantId").asText();
    }
}
