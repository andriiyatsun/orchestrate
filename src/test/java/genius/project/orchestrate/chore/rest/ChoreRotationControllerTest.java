package genius.project.orchestrate.chore.rest;

import genius.project.orchestrate.chore.RotationService;

import genius.project.orchestrate.chore.dto.RotationScheduleResponse;
import genius.project.orchestrate.user.UserSummary;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(ChoreRotationController.class)
@AutoConfigureMockMvc(addFilters = false)
class ChoreRotationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RotationService rotationService;

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_A = UUID.randomUUID();
    private static final UUID USER_B = UUID.randomUUID();

    @Test
    @DisplayName("GET rotation returns schedule")
    void getRotation() throws Exception {
        RotationScheduleResponse response = new RotationScheduleResponse(
                CHORE_ID, List.of(new UserSummary(USER_A, "Анна"), new UserSummary(USER_B, "Богдан")),
                new UserSummary(USER_A, "Анна"), 3, Instant.now());
        when(rotationService.getScheduleInHousehold(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.of(response));

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/rotation", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.choreId").value(CHORE_ID.toString()))
                .andExpect(jsonPath("$.cycleNumber").value(3))
                .andExpect(jsonPath("$.currentResponsible.id").value(USER_A.toString()))
                .andExpect(jsonPath("$.order[1].displayName").value("Богдан"))
                .andExpect(jsonPath("$.order.length()").value(2));
    }

    @Test
    @DisplayName("GET rotation 404 when no schedule")
    void getRotation_NotFound() throws Exception {
        when(rotationService.getScheduleInHousehold(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/rotation", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("NO_ROTATION_SCHEDULE"));
    }
}