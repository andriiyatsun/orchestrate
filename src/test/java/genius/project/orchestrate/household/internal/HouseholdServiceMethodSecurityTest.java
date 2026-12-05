package genius.project.orchestrate.household.internal;

import genius.project.orchestrate.household.HouseholdService;
import genius.project.orchestrate.household.MembershipPermission;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.repository.HouseholdRepository;
import genius.project.orchestrate.household.internal.repository.InvitationCodeRepository;
import genius.project.orchestrate.household.internal.repository.MembershipRepository;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.support.SecurityContexts;
import genius.project.orchestrate.user.client.UserClient;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mapstruct.factory.Mappers;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationEventPublisher;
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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@SpringJUnitConfig(HouseholdServiceMethodSecurityTest.Config.class)
class HouseholdServiceMethodSecurityTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();
    private static final UUID OTHER_ID = UUID.randomUUID();

    @Autowired
    private HouseholdService householdService;

    @MockitoBean
    private HouseholdRepository householdRepository;

    @MockitoBean
    private MembershipRepository membershipRepository;

    @MockitoBean
    private InvitationCodeRepository invitationCodeRepository;

    @MockitoBean
    private InvitationCodeGenerator codeGenerator;

    @MockitoBean
    private UserClient userClient;

    @MockitoBean
    private CurrentUserProvider currentUserProvider;

    @MockitoBean
    private ApplicationEventPublisher eventPublisher;

    @AfterEach
    void signOut() {
        SecurityContexts.signOut();
    }

    @Test
    @DisplayName("сторонній не читає дім: AccessDeniedException до звернення до сховища")
    void outsider_CannotReadHousehold() {
        SecurityContexts.signInWithoutHouseholds(USER_ID);

        assertThatThrownBy(() -> householdService.getHousehold(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(householdRepository);
    }

    @Test
    @DisplayName("учасник із токена читає дім")
    void member_ReadsHousehold() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);
        when(householdRepository.findById(HOUSEHOLD_ID))
                .thenReturn(Optional.of(new Household(HOUSEHOLD_ID, "Дім", USER_ID, Instant.now())));

        assertThat(householdService.getHousehold(HOUSEHOLD_ID).id()).isEqualTo(HOUSEHOLD_ID);
    }

    @Test
    @DisplayName("сторонній не бачить учасників")
    void outsider_CannotListMembers() {
        SecurityContexts.signInWithoutHouseholds(USER_ID);

        assertThatThrownBy(() -> householdService.listMembers(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("без MANAGE_MEMBERS не можна змінювати права")
    void withoutManageMembers_CannotUpdatePermissions() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID, "INVITE_MEMBERS");

        assertThatThrownBy(() -> householdService.updatePermissions(HOUSEHOLD_ID, OTHER_ID, Set.of()))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("без MANAGE_MEMBERS не можна бачити зведення прав")
    void withoutManageMembers_CannotReadPermissionsSummary() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID, "CONFIRM_COMPLETIONS");

        assertThatThrownBy(() -> householdService.getPermissionsSummary(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("без MANAGE_MEMBERS не можна видалити іншого учасника, але можна вийти самому")
    void removeMember_SelfAllowed_OtherRequiresPermission() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID, "CONFIRM_COMPLETIONS");

        assertThatThrownBy(() -> householdService.removeMember(HOUSEHOLD_ID, OTHER_ID, false))
                .isInstanceOf(AccessDeniedException.class);
        assertThat(catchThrowable(() -> householdService.removeMember(HOUSEHOLD_ID, USER_ID, false)))
                .isNotInstanceOf(AccessDeniedException.class);
    }

    @Test
    @DisplayName("без INVITE_MEMBERS немає доступу до коду запрошення")
    void withoutInviteMembers_CannotManageInvitationCode() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID, "CONFIRM_COMPLETIONS");

        assertThatThrownBy(() -> householdService.createInvitationCode(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> householdService.getInvitationCode(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> householdService.revokeInvitationCode(HOUSEHOLD_ID))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(codeGenerator);
    }

    @Test
    @DisplayName("право, видане після входу, підтверджується даними БД")
    void permissionGrantedAfterLogin_ConfirmedByDatabase() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);
        when(membershipRepository.find(any(), any())).thenReturn(Optional.empty());
        when(membershipRepository.find(HOUSEHOLD_ID, USER_ID)).thenReturn(Optional.of(
                new genius.project.orchestrate.household.internal.domain.Membership(
                        HOUSEHOLD_ID, USER_ID, Set.of(MembershipPermission.INVITE_MEMBERS), Instant.now())));

        assertThat(catchThrowable(() -> householdService.getInvitationCode(HOUSEHOLD_ID)))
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
        HouseholdDtoMapper householdDtoMapper() {
            return Mappers.getMapper(HouseholdDtoMapper.class);
        }

        @Bean
        HouseholdServiceImpl householdService(HouseholdRepository householdRepository,
                                              MembershipRepository membershipRepository,
                                              InvitationCodeRepository invitationCodeRepository,
                                              InvitationCodeGenerator codeGenerator,
                                              UserClient userClient,
                                              CurrentUserProvider currentUserProvider,
                                              ApplicationEventPublisher eventPublisher,
                                              HouseholdDtoMapper dtoMapper) {
            return new HouseholdServiceImpl(householdRepository, membershipRepository, invitationCodeRepository,
                    codeGenerator, userClient, currentUserProvider, eventPublisher, dtoMapper, Clock.systemUTC());
        }

        @Bean
        HouseholdAccess householdAccess(HouseholdClient householdService) {
            return new HouseholdAccess(householdService);
        }
    }
}
