package genius.project.orchestrate.chore.rest;

import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ConfirmationStatus;

import genius.project.orchestrate.chore.dto.CompletionResponse;
import genius.project.orchestrate.chore.dto.ConfirmationDecisionRequest;
import genius.project.orchestrate.chore.exception.InvalidConfirmationStatusException;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.user.UserSummary;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import tools.jackson.databind.json.JsonMapper;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(ChoreCompletionController.class)
@AutoConfigureMockMvc(addFilters = false)
class ChoreCompletionControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private JsonMapper jsonMapper;

    @MockitoBean
    private ChoreCompletionService choreCompletionService;

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID COMPLETION_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID CONFIRMER_ID = UUID.randomUUID();

    private static CompletionResponse pendingResponse() {
        return new CompletionResponse(COMPLETION_ID, CHORE_ID, new UserSummary(USER_ID, "Анна"), Instant.now(),
                ConfirmationStatus.PENDING, null, null, null);
    }

    @Test
    @DisplayName("POST .../completions marks the chore complete and returns 201 Created")
    void markCompleted_ReturnsCreated() throws Exception {
        when(choreCompletionService.markCompleted(HOUSEHOLD_ID, CHORE_ID)).thenReturn(pendingResponse());

        mockMvc.perform(post("/api/v1/households/{householdId}/chores/{choreId}/completions", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isCreated())
                .andExpect(header().exists("Location"))
                .andExpect(jsonPath("$.id").value(COMPLETION_ID.toString()))
                .andExpect(jsonPath("$.choreId").value(CHORE_ID.toString()))
                .andExpect(jsonPath("$.completedBy.id").value(USER_ID.toString()))
                .andExpect(jsonPath("$.status").value("PENDING"));

        verify(choreCompletionService).markCompleted(HOUSEHOLD_ID, CHORE_ID);
    }

    @Test
    @DisplayName("GET .../completions returns the list")
    void listCompletions_ReturnsList() throws Exception {
        CompletionResponse confirmed = new CompletionResponse(COMPLETION_ID, CHORE_ID, new UserSummary(USER_ID, "Анна"), Instant.now(),
                ConfirmationStatus.CONFIRMED, new UserSummary(CONFIRMER_ID, "Богдан"), Instant.now(), null);
        when(choreCompletionService.listCompletions(HOUSEHOLD_ID, CHORE_ID)).thenReturn(List.of(confirmed));

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/completions", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(COMPLETION_ID.toString()))
                .andExpect(jsonPath("$[0].status").value("CONFIRMED"));
    }

    @Test
    @DisplayName("GET .../completions/{completionId} returns the completion")
    void getCompletion_ReturnsSingleCompletion() throws Exception {
        CompletionResponse response = new CompletionResponse(COMPLETION_ID, CHORE_ID, new UserSummary(USER_ID, "Анна"), Instant.now(),
                ConfirmationStatus.NOT_REQUIRED, null, null, null);
        when(choreCompletionService.getCompletion(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID)).thenReturn(response);

        mockMvc.perform(get("/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}", HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(COMPLETION_ID.toString()))
                .andExpect(jsonPath("$.status").value("NOT_REQUIRED"));
    }

    @Test
    @DisplayName("POST .../confirmation with approved=true returns confirmed")
    void decideConfirmation_WhenApproved_ReturnsConfirmed() throws Exception {
        ConfirmationDecisionRequest request = new ConfirmationDecisionRequest(true, null);
        CompletionResponse confirmed = new CompletionResponse(COMPLETION_ID, CHORE_ID, new UserSummary(USER_ID, "Анна"), Instant.now(),
                ConfirmationStatus.CONFIRMED, new UserSummary(CONFIRMER_ID, "Богдан"), Instant.now(), null);

        when(choreCompletionService.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID, true, null)).thenReturn(confirmed);

        mockMvc.perform(post("/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andExpect(jsonPath("$.confirmedBy.id").value(CONFIRMER_ID.toString()));

        verify(choreCompletionService).decideConfirmation(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID, true, null);
    }

    @Test
    @DisplayName("POST .../confirmation for an already-resolved completion returns 409")
    void decideConfirmation_WhenTransitionIllegal_ReturnsUnprocessableContent() throws Exception {
        ConfirmationDecisionRequest request = new ConfirmationDecisionRequest(false, null);

        when(choreCompletionService.decideConfirmation(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID, false, null))
                .thenThrow(new InvalidConfirmationStatusException(
                        COMPLETION_ID, ConfirmationStatus.CONFIRMED, ConfirmationStatus.REJECTED));

        mockMvc.perform(post("/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.code").value("INVALID_CONFIRMATION_STATUS"));
    }

    @Test
    @DisplayName("POST .../confirmation without approved returns 400 Bad Request")
    void decideConfirmation_WithMissingApproved_ReturnsBadRequest() throws Exception {
        ConfirmationDecisionRequest request = new ConfirmationDecisionRequest(null, null);

        mockMvc.perform(post("/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}/confirmation",
                        HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(jsonMapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("DELETE .../completions/{completionId} returns 204 No Content")
    void deleteCompletion_ReturnsNoContent() throws Exception {
        mockMvc.perform(delete("/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}", HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID))
                .andExpect(status().isNoContent());

        verify(choreCompletionService).deleteCompletion(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID);
    }

    @Test
    @DisplayName("DELETE .../completions/{completionId} for a confirmed completion returns 409 Conflict")
    void deleteCompletion_WhenNotDeletable_ReturnsConflict() throws Exception {
        doThrow(new BusinessRuleViolationException("COMPLETION_NOT_DELETABLE", "cannot delete"))
                .when(choreCompletionService).deleteCompletion(HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID);

        mockMvc.perform(delete("/api/v1/households/{householdId}/chores/{choreId}/completions/{completionId}", HOUSEHOLD_ID, CHORE_ID, COMPLETION_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("COMPLETION_NOT_DELETABLE"));
    }

    @Test
    @DisplayName("Одночасна зміна даних → 409 CONCURRENT_MODIFICATION без внутрішніх деталей")
    void markCompleted_WhenConcurrentlyModified_ReturnsConflict() throws Exception {
        when(choreCompletionService.markCompleted(HOUSEHOLD_ID, CHORE_ID))
                .thenThrow(new ObjectOptimisticLockingFailureException("ChoreCompletion", COMPLETION_ID));

        mockMvc.perform(post("/api/v1/households/{householdId}/chores/{choreId}/completions", HOUSEHOLD_ID, CHORE_ID))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CONCURRENT_MODIFICATION"))
                .andExpect(jsonPath("$.detail").value(containsString("already been changed")))
                .andExpect(jsonPath("$.detail").value(not(containsString("ChoreCompletion"))));
    }
}