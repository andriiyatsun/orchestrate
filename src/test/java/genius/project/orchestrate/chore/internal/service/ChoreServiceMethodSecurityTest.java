package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.chore.ChoreDifficulty;
import genius.project.orchestrate.chore.ChoreCompletionService;
import genius.project.orchestrate.chore.ChoreLifecycleService;
import genius.project.orchestrate.chore.ChoreParticipantService;
import genius.project.orchestrate.chore.RotationService;
import genius.project.orchestrate.chore.internal.domain.Chore;
import genius.project.orchestrate.chore.internal.repository.ChoreCompletionRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreParticipantRepository;
import genius.project.orchestrate.chore.internal.repository.ChoreRepository;
import genius.project.orchestrate.chore.internal.repository.RotationRepository;
import genius.project.orchestrate.chore.internal.repository.ScheduledSwapRepository;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.household.internal.HouseholdAccess;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.user.client.UserClient;
import genius.project.orchestrate.support.SecurityContexts;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import java.time.Clock;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(ChoreServiceMethodSecurityTest.Config.class)
class ChoreServiceMethodSecurityTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID OTHER_HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();

    @Autowired
    private ChoreLifecycleService lifecycleService;

    @Autowired
    private ChoreParticipantService participantService;

    @Autowired
    private ChoreCompletionService completionService;

    @MockitoBean
    private ChoreRepository choreRepository;

    @MockitoBean
    private ChoreParticipantRepository participantRepository;

    @MockitoBean
    private ChoreCompletionRepository completionRepository;

    @MockitoBean
    private ScheduledSwapRepository scheduledSwapRepository;

    @MockitoBean
    private RotationService rotationService;

    @MockitoBean
    private HouseholdClient householdClient;

    @MockitoBean
    private CurrentUserProvider currentUserProvider;

    @AfterEach
    void signOut() {
        SecurityContexts.signOut();
    }

    @Test
    @DisplayName("сторонній не бачить обов'язки дому: відмова до звернення до сховища")
    void outsider_CannotListChores() {
        SecurityContexts.signInWithoutHouseholds(USER_ID);

        assertThatThrownBy(() -> lifecycleService.listChores(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(choreRepository);
    }

    @Test
    @DisplayName("учасник без MANAGE_CHORES не створює, не змінює і не видаляє обов'язки")
    void withoutManageChores_CannotChangeChores() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID, "CONFIRM_COMPLETIONS");

        assertThatThrownBy(() -> lifecycleService.createChore(HOUSEHOLD_ID, "Посуд", null, 3, false, ChoreDifficulty.MEDIUM))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> lifecycleService.updateChore(HOUSEHOLD_ID, CHORE_ID, "Посуд", null, 3, false, ChoreDifficulty.MEDIUM))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> lifecycleService.deleteChore(HOUSEHOLD_ID, CHORE_ID))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(choreRepository);
    }

    @Test
    @DisplayName("учасник свого дому не читає обов'язок іншого дому через свій шлях: 404")
    void member_ChoreOfOtherHousehold_NotFound() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);
        when(choreRepository.findById(CHORE_ID)).thenReturn(Optional.of(
                new Chore(CHORE_ID, OTHER_HOUSEHOLD_ID, "Посуд", null, 3, false, ChoreDifficulty.MEDIUM, Instant.now())));

        assertThatThrownBy(() -> lifecycleService.getChore(HOUSEHOLD_ID, CHORE_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("учасник чужого дому не дістається до його обов'язку")
    void outsider_CannotReadChoreOfOtherHousehold() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);

        assertThatThrownBy(() -> lifecycleService.getChore(OTHER_HOUSEHOLD_ID, CHORE_ID))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> completionService.listCompletions(OTHER_HOUSEHOLD_ID, CHORE_ID))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> participantService.joinChore(OTHER_HOUSEHOLD_ID, CHORE_ID))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("без ASSIGN_PARTICIPANTS не можна додати іншого до групи виконання")
    void withoutAssignParticipants_CannotAddParticipant() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID, "MANAGE_CHORES");

        assertThatThrownBy(() -> participantService.addParticipant(HOUSEHOLD_ID, CHORE_ID, OTHER_ID))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("вийти з групи можна самому, прибрати іншого — лише з MANAGE_CHORES")
    void removeParticipant_SelfAllowed_OtherRequiresPermission() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);

        assertThatThrownBy(() -> participantService.removeMember(HOUSEHOLD_ID, CHORE_ID, OTHER_ID))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(catchThrowable(() -> participantService.removeMember(HOUSEHOLD_ID, CHORE_ID, USER_ID)))
                .isNotInstanceOf(AccessDeniedException.class);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class Config {

        @Bean
        static AnnotationTemplateExpressionDefaults annotationTemplateExpressionDefaults() {
            return new AnnotationTemplateExpressionDefaults();
        }

        @Bean
        ChoreLifecycleServiceImpl choreLifecycleService(ChoreRepository choreRepository,
                                                        CurrentUserProvider currentUserProvider) {
            return new ChoreLifecycleServiceImpl(choreRepository, mock(RotationRepository.class),
                    mock(ScheduledSwapRepository.class), mock(ChoreCompletionRepository.class),
                    mock(UserClient.class), Clock.systemUTC(), currentUserProvider,
                    mock(ChoreHouseholdIndex.class));
        }

        @Bean
        ChoreParticipantServiceImpl choreParticipantService(ChoreRepository choreRepository,
                                                            ChoreParticipantRepository participantRepository,
                                                            ChoreCompletionRepository completionRepository,
                                                            ScheduledSwapRepository scheduledSwapRepository,
                                                            RotationService rotationService,
                                                            HouseholdClient householdClient,
                                                            CurrentUserProvider currentUserProvider) {
            return new ChoreParticipantServiceImpl(choreRepository, participantRepository, completionRepository,
                    scheduledSwapRepository, rotationService, householdClient, currentUserProvider,
                    Clock.systemUTC(), mock(UserClient.class), mock(ChoreHouseholdIndex.class));
        }

        @Bean
        ChoreCompletionServiceImpl choreCompletionService(ChoreRepository choreRepository,
                                                          ChoreCompletionRepository completionRepository,
                                                          RotationService rotationService,
                                                          HouseholdClient householdClient,
                                                          CurrentUserProvider currentUserProvider) {
            return new ChoreCompletionServiceImpl(choreRepository, completionRepository, rotationService,
                    householdClient, Clock.systemUTC(), currentUserProvider, mock(UserClient.class),
                    mock(org.springframework.context.ApplicationEventPublisher.class));
        }

        @Bean
        HouseholdAccess householdAccess(HouseholdClient householdClient) {
            return new HouseholdAccess(householdClient);
        }
    }
}
