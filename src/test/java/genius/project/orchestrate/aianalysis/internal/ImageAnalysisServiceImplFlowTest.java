package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import genius.project.orchestrate.common.exception.ValidationException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ImageAnalysisServiceImplFlowTest {

    private static final UUID HOUSEHOLD_ID = UUID.randomUUID();
    private static final String CACHE_KEY = "cache-key";
    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};

    private SpringDataImageAnalysisRepository repository;
    private Validator validator;
    private ModelCallGuard guard;
    private RoomAnalysisCache cache;
    private ImageAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        repository = mock(SpringDataImageAnalysisRepository.class);
        validator = mock(Validator.class);
        guard = mock(ModelCallGuard.class);
        cache = mock(RoomAnalysisCache.class);
        service = new ImageAnalysisServiceImpl(mock(ChatClient.class), repository, validator,
                JsonMapper.builder().build(),
                Clock.fixed(Instant.parse("2026-05-01T10:00:00Z"), ZoneOffset.UTC),
                guard, cache, new SimpleMeterRegistry(), "test-model");
        when(cache.keyOf(any(), any())).thenReturn(CACHE_KEY);
        when(repository.save(any(ImageAnalysisEntity.class))).thenAnswer(inv -> inv.getArgument(0));
    }

    @Test
    @DisplayName("null content is rejected as EMPTY_FILE before any other work")
    void nullContent() {
        assertThatThrownBy(() -> service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", null))
                .isInstanceOf(ValidationException.class)
                .extracting("errorCode").isEqualTo("EMPTY_FILE");
        verifyNoInteractions(guard, repository);
    }

    @Test
    @DisplayName("a valid model answer is stored in the cache and saved without the fallback flag")
    void successfulModelAnswer() {
        RoomAnalysisResult result = validResult();
        doReturn(result).when(guard).call(any());

        ImageAnalysisResponse response = service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG);

        assertThat(response.fallback()).isFalse();
        assertThat(response.result()).isEqualTo(result);
        verify(cache).store(CACHE_KEY, result);
    }

    @Test
    @DisplayName("a cached answer skips the model and is not stored again")
    void cachedAnswer() {
        RoomAnalysisResult result = validResult();
        when(cache.find(CACHE_KEY)).thenReturn(Optional.of(result));

        ImageAnalysisResponse response = service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG);

        assertThat(response.fallback()).isFalse();
        assertThat(response.result()).isEqualTo(result);
        verifyNoInteractions(guard);
        verify(cache, never()).store(any(), any());
    }

    @Test
    @DisplayName("an empty model response falls back and is not cached")
    void emptyModelResponse() {
        doReturn(null).when(guard).call(any());

        ImageAnalysisResponse response = service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG);

        assertFallback(response);
    }

    @Test
    @DisplayName("a response that violates the schema falls back and is not cached")
    void schemaViolation() {
        RoomAnalysisResult result = validResult();
        doReturn(result).when(guard).call(any());
        @SuppressWarnings("unchecked")
        ConstraintViolation<RoomAnalysisResult> violation = mock(ConstraintViolation.class);
        when(violation.getMessage()).thenReturn("must not be blank");
        when(validator.validate(result)).thenReturn(Set.of(violation));

        ImageAnalysisResponse response = service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG);

        assertFallback(response);
    }

    @Test
    @DisplayName("suggestions that do not fit the column fall back and are not cached")
    void oversizedSuggestions() {
        ChoreSuggestion huge = new ChoreSuggestion("Dishes", "x".repeat(9000), 1, 10, RoomZone.KITCHEN);
        RoomAnalysisResult result = new RoomAnalysisResult(
                PhotoStatus.USABLE, RoomZone.KITCHEN, "Kitchen", List.of(huge));
        doReturn(result).when(guard).call(any());

        ImageAnalysisResponse response = service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG);

        assertFallback(response);
    }

    @Test
    @DisplayName("a model timeout falls back and is not cached")
    void modelTimeout() {
        doThrow(new ModelCallTimeoutException(Duration.ofSeconds(1))).when(guard).call(any());

        ImageAnalysisResponse response = service.analyzeRoomPhoto(HOUSEHOLD_ID, "room.png", PNG);

        assertFallback(response);
    }

    private void assertFallback(ImageAnalysisResponse response) {
        assertThat(response.fallback()).isTrue();
        assertThat(response.result()).isEqualTo(ImageAnalysisServiceImpl.FALLBACK_RESULT);
        verify(cache, never()).store(any(), any());
    }

    private static RoomAnalysisResult validResult() {
        return new RoomAnalysisResult(PhotoStatus.USABLE, RoomZone.KITCHEN, "Kitchen", List.of());
    }
}
