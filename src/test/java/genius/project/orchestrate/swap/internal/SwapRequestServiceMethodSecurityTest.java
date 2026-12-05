package genius.project.orchestrate.swap.internal;

import genius.project.orchestrate.chore.SwapType;
import genius.project.orchestrate.chore.client.ChoreClient;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.household.internal.HouseholdAccess;
import genius.project.orchestrate.identity.CurrentUserProvider;
import genius.project.orchestrate.support.SecurityContexts;
import genius.project.orchestrate.swap.SwapRequestService;
import genius.project.orchestrate.swap.dto.SwapRequestRequest;
import genius.project.orchestrate.swap.internal.repository.SwapRequestRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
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
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringJUnitConfig(SwapRequestServiceMethodSecurityTest.Config.class)
class SwapRequestServiceMethodSecurityTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID OTHER_HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID CHORE_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Autowired
    private SwapRequestService swapRequestService;

    @MockitoBean
    private SwapRequestRepository repository;

    @MockitoBean
    private CurrentUserProvider currentUserProvider;

    @MockitoBean
    private ChoreClient choreClient;

    @MockitoBean
    private ApplicationEventPublisher eventPublisher;

    @MockitoBean
    private SwapRequestResponseMapper responseMapper;

    @MockitoBean
    private HouseholdClient householdClient;

    @AfterEach
    void signOut() {
        SecurityContexts.signOut();
    }

    @Test
    @DisplayName("учасник іншого дому не читає і не створює запитів на обмін")
    void outsider_CannotUseSwapRequests() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);

        assertThatThrownBy(() -> swapRequestService.getSwapRequests(OTHER_HOUSEHOLD_ID, CHORE_ID, null))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> swapRequestService.createSwapRequest(OTHER_HOUSEHOLD_ID, CHORE_ID,
                new SwapRequestRequest(UUID.randomUUID(), SwapType.PERMANENT, null)))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(repository, choreClient);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class Config {

        @Bean
        static AnnotationTemplateExpressionDefaults annotationTemplateExpressionDefaults() {
            return new AnnotationTemplateExpressionDefaults();
        }

        @Bean
        SwapRequestServiceImpl swapRequestService(SwapRequestRepository repository,
                                                  CurrentUserProvider currentUserProvider,
                                                  ChoreClient choreClient,
                                                  ApplicationEventPublisher eventPublisher,
                                                  SwapRequestResponseMapper responseMapper) {
            return new SwapRequestServiceImpl(repository, currentUserProvider, choreClient, eventPublisher,
                    responseMapper, Clock.systemUTC());
        }

        @Bean
        HouseholdAccess householdAccess(HouseholdClient householdClient) {
            return new HouseholdAccess(householdClient);
        }
    }
}
