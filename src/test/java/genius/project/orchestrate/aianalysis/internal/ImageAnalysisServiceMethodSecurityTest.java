package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.household.client.HouseholdClient;
import genius.project.orchestrate.household.internal.HouseholdAccess;
import genius.project.orchestrate.support.SecurityContexts;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.Validator;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.Pageable;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.core.annotation.AnnotationTemplateExpressionDefaults;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verifyNoInteractions;

@SpringJUnitConfig(ImageAnalysisServiceMethodSecurityTest.Config.class)
class ImageAnalysisServiceMethodSecurityTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID OTHER_HOUSEHOLD_ID = UUID.randomUUID();
    private static final UUID USER_ID = UUID.randomUUID();

    @Autowired
    private ImageAnalysisService imageAnalysisService;

    @MockitoBean
    private ChatClient chatClient;

    @MockitoBean
    private SpringDataImageAnalysisRepository repository;

    @MockitoBean
    private Validator validator;

    @MockitoBean
    private HouseholdClient householdClient;

    @AfterEach
    void signOut() {
        SecurityContexts.signOut();
    }

    @Test
    @DisplayName("учасник іншого дому не аналізує фото і не бачить історії: модель і сховище не викликаються")
    void outsider_CannotAnalyzeOrReadHistory() {
        SecurityContexts.signInAsMember(USER_ID, HOUSEHOLD_ID);

        assertThatThrownBy(() -> imageAnalysisService.analyzeRoomPhoto(
                OTHER_HOUSEHOLD_ID, "room.png", new byte[]{1}))
                .isInstanceOf(AccessDeniedException.class);
        assertThatThrownBy(() -> imageAnalysisService.findHistory(OTHER_HOUSEHOLD_ID, null, null, null, Pageable.unpaged()))
                .isInstanceOf(AccessDeniedException.class);
        verifyNoInteractions(chatClient, repository);
    }

    @Configuration(proxyBeanMethods = false)
    @EnableMethodSecurity
    static class Config {

        @Bean
        static AnnotationTemplateExpressionDefaults annotationTemplateExpressionDefaults() {
            return new AnnotationTemplateExpressionDefaults();
        }

        @Bean
        ImageAnalysisServiceImpl imageAnalysisService(ChatClient chatClient,
                                                      SpringDataImageAnalysisRepository repository,
                                                      Validator validator) {
            return new ImageAnalysisServiceImpl(chatClient, repository, validator, JsonMapper.builder().build(),
                    Clock.systemUTC(), new ModelCallGuard(1, Duration.ofSeconds(25)),
                    new RoomAnalysisCache(new ConcurrentMapCacheManager()), new SimpleMeterRegistry(), "test-model");
        }

        @Bean
        HouseholdAccess householdAccess(HouseholdClient householdClient) {
            return new HouseholdAccess(householdClient);
        }
    }
}
