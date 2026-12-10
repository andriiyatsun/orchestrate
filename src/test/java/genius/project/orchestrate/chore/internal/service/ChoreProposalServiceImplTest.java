package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreProposalDecidedEvent;
import genius.project.orchestrate.chore.ChoreProposalStatus;
import genius.project.orchestrate.chore.ChoreProposedEvent;
import genius.project.orchestrate.chore.dto.ChoreProposalResponse;
import genius.project.orchestrate.chore.dto.ChoreResponse;
import genius.project.orchestrate.chore.internal.persistence.ChoreProposalEntity;
import genius.project.orchestrate.chore.internal.persistence.SpringDataChoreProposalRepository;
import genius.project.orchestrate.common.exception.BusinessRuleViolationException;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ChoreProposalServiceImplTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID PROPOSER = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final UUID ADMIN = UUID.fromString("00000000-0000-0000-0000-000000000002");
    private static final UUID MEMBER = UUID.fromString("00000000-0000-0000-0000-000000000003");
    private static final Instant NOW = Instant.parse("2026-12-10T20:00:00Z");

    private final SpringDataChoreProposalRepository repository = mock(SpringDataChoreProposalRepository.class);
    private final ChoreLifecycleService lifecycleService = mock(ChoreLifecycleService.class);
    private final HouseholdClient householdClient = mock(HouseholdClient.class);
    private final UserClient userClient = mock(UserClient.class);
    private final CurrentUserProvider currentUserProvider = mock(CurrentUserProvider.class);
    private final ApplicationEventPublisher eventPublisher = mock(ApplicationEventPublisher.class);

    private ChoreProposalServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new ChoreProposalServiceImpl(repository, lifecycleService, householdClient, userClient,
                currentUserProvider, eventPublisher, Clock.fixed(NOW, ZoneOffset.UTC));
        when(repository.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(userClient.displayNamesOf(any())).thenReturn(Map.of(PROPOSER, "Олег", ADMIN, "Анна"));
    }

    @Test
    @DisplayName("пропозиція зберігається на розгляді й сповіщає лише мешканців з правом керувати обов'язками")
    void propose_SavesPendingAndNotifiesManagers() {
        when(currentUserProvider.getUserId()).thenReturn(PROPOSER);
        when(householdClient.memberIdsOf(HOUSEHOLD_ID)).thenReturn(List.of(PROPOSER, ADMIN, MEMBER));
        when(householdClient.hasPermission(HOUSEHOLD_ID, ADMIN, MembershipPermission.MANAGE_CHORES)).thenReturn(true);
        when(householdClient.hasPermission(HOUSEHOLD_ID, MEMBER, MembershipPermission.MANAGE_CHORES)).thenReturn(false);

        ChoreProposalResponse response = service.propose(HOUSEHOLD_ID, "Помити вікна", null, 30, false, null);

        assertThat(response.status()).isEqualTo(ChoreProposalStatus.PENDING);
        assertThat(response.difficulty()).isEqualTo(ChoreDifficulty.MEDIUM);
        assertThat(response.proposedBy().displayName()).isEqualTo("Олег");
        ArgumentCaptor<ChoreProposedEvent> event = ArgumentCaptor.forClass(ChoreProposedEvent.class);
        verify(eventPublisher).publishEvent(event.capture());
        assertThat(event.getValue().recipientIds()).containsExactly(ADMIN);
        assertThat(event.getValue().proposedByName()).isEqualTo("Олег");
    }

    @Test
    @DisplayName("прийняття створює обов'язок з параметрами пропозиції та сповіщає автора")
    void accept_CreatesChoreAndNotifiesProposer() {
        ChoreProposalEntity proposal = pending();
        UUID choreId = UUID.randomUUID();
        when(currentUserProvider.getUserId()).thenReturn(ADMIN);
        when(repository.findById(proposal.getId())).thenReturn(Optional.of(proposal));
        when(lifecycleService.createChore(HOUSEHOLD_ID, "Помити вікна", "Зовні", 30, true, ChoreDifficulty.HARD))
                .thenReturn(chore(choreId));

        ChoreResponse chore = service.accept(HOUSEHOLD_ID, proposal.getId());

        assertThat(chore.id()).isEqualTo(choreId);
        assertThat(proposal.getStatus()).isEqualTo(ChoreProposalStatus.ACCEPTED);
        assertThat(proposal.getChoreId()).isEqualTo(choreId);
        assertThat(proposal.getDecidedByUserId()).isEqualTo(ADMIN);
        verify(eventPublisher).publishEvent(new ChoreProposalDecidedEvent(HOUSEHOLD_ID, proposal.getId(),
                "Помити вікна", PROPOSER, true, choreId, "Анна"));
    }

    @Test
    @DisplayName("відхилення змінює статус і сповіщає автора без створення обов'язку")
    void reject_MarksRejectedAndNotifies() {
        ChoreProposalEntity proposal = pending();
        when(currentUserProvider.getUserId()).thenReturn(ADMIN);
        when(repository.findById(proposal.getId())).thenReturn(Optional.of(proposal));

        ChoreProposalResponse response = service.reject(HOUSEHOLD_ID, proposal.getId());

        assertThat(response.status()).isEqualTo(ChoreProposalStatus.REJECTED);
        verify(lifecycleService, never()).createChore(any(), any(), any(), anyInt(), anyBoolean(), any());
        verify(eventPublisher).publishEvent(new ChoreProposalDecidedEvent(HOUSEHOLD_ID, proposal.getId(),
                "Помити вікна", PROPOSER, false, null, "Анна"));
    }

    @Test
    @DisplayName("повторне рішення по вже розглянутій пропозиції заборонене")
    void accept_AlreadyDecided_Throws() {
        ChoreProposalEntity proposal = pending();
        proposal.reject(ADMIN, NOW);
        when(currentUserProvider.getUserId()).thenReturn(ADMIN);
        when(repository.findById(proposal.getId())).thenReturn(Optional.of(proposal));

        assertThatThrownBy(() -> service.accept(HOUSEHOLD_ID, proposal.getId()))
                .isInstanceOf(BusinessRuleViolationException.class);
        verify(lifecycleService, never()).createChore(any(), any(), any(), anyInt(), anyBoolean(), any());
    }

    @Test
    @DisplayName("пропозиція з іншого дому не знаходиться")
    void reject_OtherHousehold_NotFound() {
        ChoreProposalEntity proposal = pending();
        when(repository.findById(proposal.getId())).thenReturn(Optional.of(proposal));

        assertThatThrownBy(() -> service.reject(UUID.randomUUID(), proposal.getId()))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static ChoreProposalEntity pending() {
        return new ChoreProposalEntity(UUID.randomUUID(), HOUSEHOLD_ID, PROPOSER, "Помити вікна", "Зовні", 30,
                true, ChoreDifficulty.HARD, NOW.minusSeconds(3600));
    }

    private static ChoreResponse chore(UUID id) {
        return new ChoreResponse(id, HOUSEHOLD_ID, "Помити вікна", "Зовні", 30, true, false, NOW,
                null, 0, false, false, ChoreDifficulty.HARD);
    }
}
