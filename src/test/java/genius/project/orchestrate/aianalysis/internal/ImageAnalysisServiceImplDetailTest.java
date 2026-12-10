package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ImageAnalysisServiceImplDetailTest {

    private static final UUID HOUSEHOLD_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final UUID ANALYSIS_ID = UUID.fromString("55555555-5555-5555-5555-555555555555");
    private static final String SUGGESTIONS = """
            [{"name":"Помити посуд","description":"Помити посуд у мийці","recurrenceDays":1,\
            "estimatedMinutes":15,"zone":"KITCHEN"},\
            {"name":"Винести сміття","description":"Винести пакет","recurrenceDays":2,\
            "estimatedMinutes":5,"zone":"KITCHEN"}]""";

    private SpringDataImageAnalysisRepository repository;
    private ImageAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(SpringDataImageAnalysisRepository.class);
        service = new ImageAnalysisServiceImpl(mock(ChatClient.class), repository, mock(Validator.class),
                JsonMapper.builder().build(),
                Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC),
                mock(ModelCallGuard.class), mock(RoomAnalysisCache.class), new SimpleMeterRegistry(), "test-model");
    }

    @Test
    @DisplayName("повний результат містить усі пропозиції, а не лише опис")
    void findAnalysis_ReturnsAllSuggestions() {
        when(repository.findById(ANALYSIS_ID)).thenReturn(Optional.of(entity(HOUSEHOLD_ID)));

        ImageAnalysisResponse result = service.findAnalysis(HOUSEHOLD_ID, ANALYSIS_ID);

        assertThat(result.id()).isEqualTo(ANALYSIS_ID);
        assertThat(result.result().summary()).isEqualTo("Кухня з посудом");
        assertThat(result.result().suggestions()).hasSize(2);
        assertThat(result.result().suggestions().getFirst().estimatedMinutes()).isEqualTo(15);
        assertThat(result.processingTimeMs()).isEqualTo(1800);
    }

    @Test
    @DisplayName("аналіз іншого дому не повертається")
    void findAnalysis_OfOtherHousehold_IsNotFound() {
        when(repository.findById(ANALYSIS_ID)).thenReturn(Optional.of(entity(UUID.randomUUID())));

        assertThatThrownBy(() -> service.findAnalysis(HOUSEHOLD_ID, ANALYSIS_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    @Test
    @DisplayName("неіснуючий аналіз не знайдено")
    void findAnalysis_Missing_IsNotFound() {
        when(repository.findById(ANALYSIS_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.findAnalysis(HOUSEHOLD_ID, ANALYSIS_ID))
                .isInstanceOf(ResourceNotFoundException.class);
    }

    private static ImageAnalysisEntity entity(UUID householdId) {
        return new ImageAnalysisEntity(ANALYSIS_ID, householdId, "kitchen.jpg", "image/jpeg", PhotoStatus.USABLE,
                RoomZone.KITCHEN, "Кухня з посудом", SUGGESTIONS, "gemini-2.5-flash", false, 1800,
                Instant.parse("2026-05-01T09:00:00Z"));
    }
}
