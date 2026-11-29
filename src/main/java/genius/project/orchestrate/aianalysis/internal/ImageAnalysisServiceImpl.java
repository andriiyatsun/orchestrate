package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import genius.project.orchestrate.aianalysis.exception.InvalidModelResponseException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.stereotype.Service;
import org.springframework.util.MimeType;
import org.springframework.util.MimeTypeUtils;
import tools.jackson.databind.json.JsonMapper;

import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Свідомо без {@code @Transactional}: виклик моделі триває секунди, і тримати на цей час з'єднання з БД не можна.
 * Запис в історію виконується окремою короткою транзакцією самого репозиторію після отримання відповіді.
 */
@Service
class ImageAnalysisServiceImpl implements ImageAnalysisService {

    private static final String USER_PROMPT = "Analyze this room photo and suggest household chores.";

    private final ChatClient chatClient;
    private final ImageAnalysisRepository repository;
    private final Validator validator;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final String model;

    ImageAnalysisServiceImpl(ChatClient roomAnalysisChatClient,
                             ImageAnalysisRepository repository,
                             Validator validator,
                             JsonMapper jsonMapper,
                             Clock clock,
                             @Value("${spring.ai.google.genai.chat.model}") String model) {
        this.chatClient = roomAnalysisChatClient;
        this.repository = repository;
        this.validator = validator;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.model = model;
    }

    @Override
    public ImageAnalysisResponse analyzeRoomPhoto(String fileName, String contentType, byte[] content) {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("image content must not be empty");
        }
        MimeType mimeType = MimeTypeUtils.parseMimeType(contentType);

        long startedAt = System.nanoTime();
        RoomAnalysisResult result = chatClient.prompt()
                .user(user -> user
                        .text(USER_PROMPT)
                        .media(mimeType, new ByteArrayResource(content)))
                .call()
                .entity(RoomAnalysisResult.class);
        long processingTimeMs = (System.nanoTime() - startedAt) / 1_000_000;

        validate(result);

        ImageAnalysisEntity saved = repository.save(new ImageAnalysisEntity(
                UUID.randomUUID(),
                fileName,
                contentType,
                result.photoStatus(),
                result.dominantZone(),
                result.summary(),
                serializeSuggestions(result.suggestions()),
                model,
                false,
                processingTimeMs,
                Instant.now(clock)));

        return toResponse(saved, result);
    }

    private void validate(RoomAnalysisResult result) {
        if (result == null) {
            throw new InvalidModelResponseException("Model returned an empty response");
        }
        Set<ConstraintViolation<RoomAnalysisResult>> violations = validator.validate(result);
        if (!violations.isEmpty()) {
            String details = violations.stream()
                    .map(v -> v.getPropertyPath() + ": " + v.getMessage())
                    .sorted()
                    .collect(Collectors.joining("; "));
            throw new InvalidModelResponseException("Model response violates the result schema: " + details);
        }
    }

    private String serializeSuggestions(List<ChoreSuggestion> suggestions) {
        String json = jsonMapper.writeValueAsString(suggestions);
        if (json.length() > ImageAnalysisEntity.SUGGESTIONS_JSON_LENGTH) {
            throw new InvalidModelResponseException("Serialized suggestions exceed "
                    + ImageAnalysisEntity.SUGGESTIONS_JSON_LENGTH + " characters");
        }
        return json;
    }

    private ImageAnalysisResponse toResponse(ImageAnalysisEntity entity, RoomAnalysisResult result) {
        return new ImageAnalysisResponse(
                entity.getId(),
                entity.getFileName(),
                entity.getContentType(),
                result,
                entity.getModel(),
                entity.isFallback(),
                entity.getProcessingTimeMs(),
                entity.getCreatedAt());
    }
}
