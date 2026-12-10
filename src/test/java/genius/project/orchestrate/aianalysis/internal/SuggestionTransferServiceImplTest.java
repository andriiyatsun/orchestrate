package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.SuggestionTransferService.TransferResult;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreProposalService;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.identity.CurrentUserProvider;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SuggestionTransferServiceImplTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID USER_ID = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ANALYSIS_ID = UUID.fromString("99999999-9999-9999-9999-999999999999");

    private final ImageAnalysisService imageAnalysisService = mock(ImageAnalysisService.class);
    private final ChoreLifecycleService lifecycleService = mock(ChoreLifecycleService.class);
    private final ChoreProposalService proposalService = mock(ChoreProposalService.class);
    private final HouseholdService householdService = mock(HouseholdService.class);
    private final CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);

    private final SuggestionTransferServiceImpl service = new SuggestionTransferServiceImpl(imageAnalysisService,
            lifecycleService, proposalService, householdService, currentUserProvider);

    @BeforeEach
    void setUp() {
        when(currentUserProvider.getUserId()).thenReturn(USER_ID);
        when(imageAnalysisService.findAnalysis(HOUSEHOLD_ID, ANALYSIS_ID)).thenReturn(new ImageAnalysisResponse(
                ANALYSIS_ID, "kitchen.jpg", "image/jpeg",
                new RoomAnalysisResult(PhotoStatus.USABLE, RoomZone.KITCHEN, "Кухня", List.of(
                        new ChoreSuggestion("Помити посуд", "У мийці", 1, 10, RoomZone.KITCHEN),
                        new ChoreSuggestion("Протерти плиту", "Від жиру", 7, 25, RoomZone.KITCHEN),
                        new ChoreSuggestion("Помити холодильник", "Всередині", 30, 60, RoomZone.KITCHEN))),
                "gemini", false, 1000, Instant.now()));
    }

    @Test
    @DisplayName("з правом керувати обов'язками вибрані пропозиції одразу стають обов'язками зі складністю за часом")
    void transfer_WithManageChores_CreatesChores() {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES)).thenReturn(true);

        TransferResult result = service.transfer(HOUSEHOLD_ID, ANALYSIS_ID, List.of(2, 0));

        assertThat(result).isEqualTo(new TransferResult(2, false));
        verify(lifecycleService).createChore(HOUSEHOLD_ID, "Помити посуд", "У мийці", 1, false, ChoreDifficulty.EASY);
        verify(lifecycleService).createChore(HOUSEHOLD_ID, "Помити холодильник", "Всередині", 30, false,
                ChoreDifficulty.HARD);
        verifyNoInteractions(proposalService);
    }

    @Test
    @DisplayName("без права керувати обов'язками вибране надсилається адміністраторам як пропозиції")
    void transfer_WithoutManageChores_Proposes() {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES)).thenReturn(false);

        TransferResult result = service.transfer(HOUSEHOLD_ID, ANALYSIS_ID, List.of(1));

        assertThat(result).isEqualTo(new TransferResult(1, true));
        verify(proposalService).propose(HOUSEHOLD_ID, "Протерти плиту", "Від жиру", 7, false, ChoreDifficulty.MEDIUM);
        verifyNoInteractions(lifecycleService);
    }

    @Test
    @DisplayName("неіснуючі й повторні індекси ігноруються")
    void transfer_IgnoresInvalidAndDuplicateIndexes() {
        when(householdService.hasPermission(HOUSEHOLD_ID, USER_ID, MembershipPermission.MANAGE_CHORES)).thenReturn(true);

        TransferResult result = service.transfer(HOUSEHOLD_ID, ANALYSIS_ID, Arrays.asList(0, 0, 5, -1, null));

        assertThat(result.transferred()).isEqualTo(1);
    }

    @Test
    @DisplayName("нічого не вибрано: помилка валідації без створення обов'язків")
    void transfer_NothingSelected_Throws() {
        assertThatThrownBy(() -> service.transfer(HOUSEHOLD_ID, ANALYSIS_ID, List.of()))
                .isInstanceOf(ValidationException.class);
        assertThatThrownBy(() -> service.transfer(HOUSEHOLD_ID, ANALYSIS_ID, null))
                .isInstanceOf(ValidationException.class);
        verifyNoInteractions(lifecycleService, proposalService);
    }
}
