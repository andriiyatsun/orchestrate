package genius.project.orchestrate.aianalysis.internal;

import com.google.genai.Client;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import jakarta.validation.Validation;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.google.genai.GoogleGenAiChatModel;
import org.springframework.ai.google.genai.GoogleGenAiChatOptions;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GeminiClientTimeoutTest {

    private static final byte[] PNG = {(byte) 0x89, 'P', 'N', 'G', '\r', '\n', 0x1A, '\n', 1, 2, 3};

    @Test
    @DisplayName("Модель не відповідає → клієнт обриває виклик за тайм-аутом і сервіс зберігає fallback")
    void hangingModel_ShouldTimeOutAndSaveFallback() throws IOException {
        List<Socket> accepted = new CopyOnWriteArrayList<>();
        SpringDataImageAnalysisRepository repository = mock(SpringDataImageAnalysisRepository.class);
        when(repository.save(any(ImageAnalysisEntity.class))).thenAnswer(invocation -> invocation.getArgument(0));

        try (ServerSocket server = new ServerSocket(0, 50, InetAddress.getLoopbackAddress());
             ValidatorFactory validatorFactory = Validation.buildDefaultValidatorFactory()) {
            Thread.ofVirtual().start(() -> acceptAndStaySilent(server, accepted));
            String baseUrl = "http://" + server.getInetAddress().getHostAddress() + ":" + server.getLocalPort();

            try (Client client = Client.builder()
                    .apiKey("test-key")
                    .httpOptions(GeminiClientConfiguration.httpOptions(Duration.ofSeconds(1))
                            .baseUrl(baseUrl)
                            .build())
                    .build()) {
                GoogleGenAiChatModel chatModel = GoogleGenAiChatModel.builder()
                        .genAiClient(client)
                        .options(GoogleGenAiChatOptions.builder().model("gemini-2.5-flash").build())
                        .build();
                ImageAnalysisServiceImpl service = new ImageAnalysisServiceImpl(
                        ChatClient.create(chatModel), repository, validatorFactory.getValidator(),
                        JsonMapper.builder().build(), Clock.systemUTC(),
                        new ModelCallGuard(1, Duration.ofSeconds(25)), analysisCache(), new SimpleMeterRegistry(), "gemini-2.5-flash");

                assertTimeoutPreemptively(Duration.ofSeconds(7), () -> {
                    ImageAnalysisResponse response = service.analyzeRoomPhoto(UUID.randomUUID(), "room.png", PNG);

                    assertThat(response.fallback()).isTrue();
                    assertThat(response.result()).isEqualTo(ImageAnalysisServiceImpl.FALLBACK_RESULT);
                });
            }
            assertThat(accepted).as("запит дійшов до сервера").isNotEmpty();
            verify(repository).save(any(ImageAnalysisEntity.class));
        } finally {
            for (Socket socket : accepted) {
                socket.close();
            }
        }
    }

    private static RoomAnalysisCache analysisCache() {
        return new RoomAnalysisCache(new ConcurrentMapCacheManager());
    }

    private static void acceptAndStaySilent(ServerSocket server, List<Socket> accepted) {
        try {
            while (!server.isClosed()) {
                accepted.add(server.accept());
            }
        } catch (IOException _) {
                // Клієнт навмисно обриває з"єднання: виняток очікуваний і не впливає на перевірку.
        }
    }
}
