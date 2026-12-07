package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import genius.project.orchestrate.aianalysis.exception.InvalidModelResponseException;
import genius.project.orchestrate.common.exception.ServiceUnavailableException;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.RequireMember;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ByteArrayResource;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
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

    private static final Logger log = LoggerFactory.getLogger(ImageAnalysisServiceImpl.class);

    private static final String USER_PROMPT = "Analyze this room photo and suggest household chores.";

    /**
     * Резервний результат, який зберігається, коли модель недоступна або повернула некоректну відповідь.
     * Поле fallback у записі історії = true; статус POOR_QUALITY обрано, бо пропозицій немає і фото не розпізнано.
     */
    static final RoomAnalysisResult FALLBACK_RESULT = new RoomAnalysisResult(
            PhotoStatus.POOR_QUALITY,
            RoomZone.OTHER,
            "Аналіз тимчасово недоступний, спробуйте пізніше",
            List.of());

    private final ChatClient chatClient;
    private final SpringDataImageAnalysisRepository repository;
    private final Validator validator;
    private final JsonMapper jsonMapper;
    private final Clock clock;
    private final ModelCallGuard modelCallGuard;
    private final String model;

    ImageAnalysisServiceImpl(ChatClient roomAnalysisChatClient,
                             SpringDataImageAnalysisRepository repository,
                             Validator validator,
                             JsonMapper jsonMapper,
                             Clock clock,
                             ModelCallGuard modelCallGuard,
                             @Value("${spring.ai.google.genai.chat.model}") String model) {
        this.chatClient = roomAnalysisChatClient;
        this.repository = repository;
        this.validator = validator;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.modelCallGuard = modelCallGuard;
        this.model = model;
    }

    @Override
    @RequireMember
    public ImageAnalysisResponse analyzeRoomPhoto(UUID householdId, String fileName, byte[] content) {
        if (content == null || content.length == 0) {
            throw new ValidationException("EMPTY_FILE", "The uploaded file is empty");
        }
        String contentType = ImageTypes.detect(content)
                .orElseThrow(() -> new ValidationException("UNSUPPORTED_IMAGE_TYPE",
                        "Only JPEG, PNG and WebP images are supported"));
        MimeType mimeType = MimeTypeUtils.parseMimeType(contentType);

        long startedAt = System.nanoTime();
        RoomAnalysisResult result;
        boolean fallback;
        try {
            result = modelCallGuard.call(() -> requestModel(mimeType, content));
            fallback = false;
        } catch (ServiceUnavailableException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("Room photo analysis failed, saving fallback result: {}", ex.getMessage());
            result = FALLBACK_RESULT;
            fallback = true;
        }
        long processingTimeMs = (System.nanoTime() - startedAt) / 1_000_000;

        ImageAnalysisEntity saved = repository.save(new ImageAnalysisEntity(
                UUID.randomUUID(),
                householdId,
                fileName,
                contentType,
                result.photoStatus(),
                result.dominantZone(),
                result.summary(),
                serializeSuggestions(result.suggestions()),
                model,
                fallback,
                processingTimeMs,
                Instant.now(clock)));

        return toResponse(saved, result);
    }

    @Override
    @RequireMember
    public Page<ImageAnalysisResponse> findHistory(UUID householdId, RoomZone dominantZone, PhotoStatus photoStatus,
                                                   Pageable pageable) {
        Page<ImageAnalysisEntity> page;
        if (dominantZone != null && photoStatus != null) {
            page = repository.findByHouseholdIdAndDominantZoneAndPhotoStatus(
                    householdId, dominantZone, photoStatus, pageable);
        } else if (dominantZone != null) {
            page = repository.findByHouseholdIdAndDominantZone(householdId, dominantZone, pageable);
        } else if (photoStatus != null) {
            page = repository.findByHouseholdIdAndPhotoStatus(householdId, photoStatus, pageable);
        } else {
            page = repository.findByHouseholdId(householdId, pageable);
        }
        return page.map(this::toHistoryResponse);
    }

    private RoomAnalysisResult requestModel(MimeType mimeType, byte[] content) {
        RoomAnalysisResult result = chatClient.prompt()
                .user(user -> user
                        .text(USER_PROMPT)
                        .media(mimeType, new ByteArrayResource(content)))
                .call()
                .entity(RoomAnalysisResult.class);
        validate(result);
        return result;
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

    private ImageAnalysisResponse toHistoryResponse(ImageAnalysisEntity entity) {
        ChoreSuggestion[] suggestions = jsonMapper.readValue(entity.getSuggestionsJson(), ChoreSuggestion[].class);
        RoomAnalysisResult result = new RoomAnalysisResult(
                entity.getPhotoStatus(),
                entity.getDominantZone(),
                entity.getSummary(),
                List.of(suggestions));
        return toResponse(entity, result);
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
