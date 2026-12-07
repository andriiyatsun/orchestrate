package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.common.exception.ValidationException;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ImageAnalysisServiceImplValidationTest {

    private ChatClient chatClient;
    private SpringDataImageAnalysisRepository repository;
    private ImageAnalysisServiceImpl service;

    @BeforeEach
    void setUp() {
        chatClient = mock(ChatClient.class);
        repository = mock(SpringDataImageAnalysisRepository.class);
        service = new ImageAnalysisServiceImpl(chatClient, repository, mock(Validator.class),
                JsonMapper.builder().build(), Clock.systemUTC(),
                new ModelCallGuard(1, Duration.ofSeconds(25)), mock(RoomAnalysisCache.class), new SimpleMeterRegistry(), "gemini-2.5-flash");
    }

    @Test
    @DisplayName("помилка в самому застосунку не маскується резервним результатом")
    void programmingErrorIsNotTurnedIntoFallback() {
        ModelCallGuard brokenGuard = mock(ModelCallGuard.class);
        when(brokenGuard.call(any())).thenThrow(new IllegalStateException("bug"));
        ImageAnalysisServiceImpl broken = new ImageAnalysisServiceImpl(chatClient, repository, mock(Validator.class),
                JsonMapper.builder().build(), Clock.systemUTC(), brokenGuard, mock(RoomAnalysisCache.class), new SimpleMeterRegistry(), "gemini-2.5-flash");
        byte[] png = {(byte) 0x89, 'P', 'N', 'G', 13, 10, 26, 10};

        assertThatThrownBy(() -> broken.analyzeRoomPhoto(UUID.randomUUID(), "room.png", png))
                .isInstanceOf(IllegalStateException.class);
        verifyNoInteractions(repository);
    }

    @Test
    @DisplayName("порожній файл відхиляється з EMPTY_FILE до виклику моделі")
    void emptyFile() {
        assertThatThrownBy(() -> service.analyzeRoomPhoto(UUID.randomUUID(), "room.png", new byte[0]))
                .isInstanceOf(ValidationException.class)
                .extracting("errorCode").isEqualTo("EMPTY_FILE");
        verifyNoInteractions(chatClient, repository);
    }

    @Test
    @DisplayName("файл не JPEG/PNG/WebP відхиляється з UNSUPPORTED_IMAGE_TYPE до виклику моделі")
    void unsupportedType() {
        assertThatThrownBy(() -> service.analyzeRoomPhoto(UUID.randomUUID(), "room.gif", "GIF89a".getBytes()))
                .isInstanceOf(ValidationException.class)
                .extracting("errorCode").isEqualTo("UNSUPPORTED_IMAGE_TYPE");
        verifyNoInteractions(chatClient, repository);
    }
}
