package genius.project.orchestrate.chore.rest;

import genius.project.orchestrate.chore.ChoreParticipantService;

import genius.project.orchestrate.chore.dto.AssignmentResponse;
import genius.project.orchestrate.user.UserSummary;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;


@WebMvcTest(ChoreAssignmentController.class)
@AutoConfigureMockMvc(addFilters = false)
class ChoreAssignmentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private ChoreParticipantService choreParticipantService;

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Test
    @DisplayName("GET .../assignment повертає поточне призначення, якщо воно активне")
    void getCurrentAssignment_WhenActive_ReturnsAssignment() throws Exception {
        AssignmentResponse response = new AssignmentResponse(CHORE_ID, new UserSummary(USER_ID, "Анна"), 3, Instant.now(), null, false);
        when(choreParticipantService.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.of(response));

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/assignment", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.choreId").value(CHORE_ID.toString()))
                .andExpect(jsonPath("$.currentResponsible.id").value(USER_ID.toString()))
                .andExpect(jsonPath("$.currentResponsible.displayName").value("Анна"))
                .andExpect(jsonPath("$.cycleNumber").value(3));
    }

    @Test
    @DisplayName("GET .../assignment для порожньої групи повертає 200 з currentResponsible = null")
    void getCurrentAssignment_WhenEmpty_ReturnsUnassigned() throws Exception {
        when(choreParticipantService.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID))
                .thenReturn(Optional.of(new AssignmentResponse(CHORE_ID, null, 2, Instant.now(), null, false)));

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/assignment", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.choreId").value(CHORE_ID.toString()))
                .andExpect(jsonPath("$.currentResponsible").isEmpty())
                .andExpect(jsonPath("$.dueAt").isEmpty())
                .andExpect(jsonPath("$.overdue").value(false));
    }

    @Test
    @DisplayName("GET .../assignment без розкладу ротації повертає 200 з currentResponsible = null")
    void getCurrentAssignment_WithoutSchedule_ReturnsUnassigned() throws Exception {
        when(choreParticipantService.getCurrentAssignment(HOUSEHOLD_ID, CHORE_ID)).thenReturn(Optional.empty());

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/assignment", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.choreId").value(CHORE_ID.toString()))
                .andExpect(jsonPath("$.currentResponsible").isEmpty())
                .andExpect(jsonPath("$.cycleNumber").value(0));
    }
}