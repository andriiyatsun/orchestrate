package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.common.exception.ResourceNotFoundException;
import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import genius.project.orchestrate.aianalysis.dto.ChoreSuggestion;
import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import genius.project.orchestrate.aianalysis.exception.InvalidModelResponseException;
import genius.project.orchestrate.audit.AuditAction;
import genius.project.orchestrate.common.exception.ValidationException;
import genius.project.orchestrate.household.RequireMember;
import io.micrometer.core.instrument.MeterRegistry;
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
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Свідомо без {@code @Transactional}: виклик моделі триває секунди, і тримати на цей час з'єднання з БД не можна.
 * Запис в історію виконується окремою короткою транзакцією самого репозиторію після отримання відповіді.
 */
@Service
class ImageAnalysisServiceImpl implements ImageAnalysisService {

    private static final Logger log = LoggerFactory.getLogger(ImageAnalysisServiceImpl.class);

    static final String ANALYSIS_METRIC = "orchestrate.ai.analysis";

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
    private final RoomAnalysisCache analysisCache;
    private final MeterRegistry meterRegistry;
    private final String model;

    ImageAnalysisServiceImpl(ChatClient roomAnalysisChatClient,
                             SpringDataImageAnalysisRepository repository,
                             Validator validator,
                             JsonMapper jsonMapper,
                             Clock clock,
                             ModelCallGuard modelCallGuard,
                             RoomAnalysisCache analysisCache,
                             MeterRegistry meterRegistry,
                             @Value("${spring.ai.google.genai.chat.model}") String model) {
        this.chatClient = roomAnalysisChatClient;
        this.repository = repository;
        this.validator = validator;
        this.jsonMapper = jsonMapper;
        this.clock = clock;
        this.modelCallGuard = modelCallGuard;
        this.analysisCache = analysisCache;
        this.meterRegistry = meterRegistry;
        this.model = model;
    }

    @Override
    @RequireMember
    @AuditAction(action = "ANALYZE_ROOM_PHOTO", logParameters = false, logResult = false,
            details = "'householdId=' + #householdId + ', fileName=' + #fileName "
                    + "+ ', sizeBytes=' + (#content == null ? 0 : #content.length)")
    public ImageAnalysisResponse analyzeRoomPhoto(UUID householdId, String fileName, byte[] content) {
        if (content == null || content.length == 0) {
            throw new ValidationException("EMPTY_FILE", "The uploaded file is empty");
        }
        String contentType = ImageTypes.detect(content)
                .orElseThrow(() -> new ValidationException("UNSUPPORTED_IMAGE_TYPE",
                        "Only JPEG, PNG and WebP images are supported"));
        MimeType mimeType = MimeTypeUtils.parseMimeType(contentType);

        String cacheKey = analysisCache.keyOf(householdId, content);
        long startedAt = System.nanoTime();
        RoomAnalysisResult result;
        String suggestionsJson;
        boolean fallback;
        String outcome;
        try {
            Optional<RoomAnalysisResult> cached = analysisCache.find(cacheKey);
            result = cached.orElseGet(() -> modelCallGuard.call(() -> requestModel(mimeType, content)));
            validate(result);
            suggestionsJson = serializeSuggestions(result.suggestions());
            fallback = false;
            outcome = cached.isPresent() ? "cached" : "success";
            if (cached.isEmpty()) {
                analysisCache.store(cacheKey, result);
            }
        } catch (ModelCallException | ModelCallTimeoutException | InvalidModelResponseException ex) {
            log.warn("Room photo analysis failed, saving fallback result: reason={}",
                    ex.getClass().getSimpleName(), ex);
            result = FALLBACK_RESULT;
            suggestionsJson = serializeSuggestions(result.suggestions());
            fallback = true;
            outcome = "fallback";
        }
        long elapsedNanos = System.nanoTime() - startedAt;
        long processingTimeMs = elapsedNanos / 1_000_000;
        meterRegistry.timer(ANALYSIS_METRIC, "outcome", outcome).record(elapsedNanos, TimeUnit.NANOSECONDS);

        ImageAnalysisEntity saved = repository.save(new ImageAnalysisEntity(
                UUID.randomUUID(),
                householdId,
                fileName,
                contentType,
                result.photoStatus(),
                result.dominantZone(),
                result.summary(),
                suggestionsJson,
                model,
                fallback,
                processingTimeMs,
                Instant.now(clock)));

        return toResponse(saved, result);
    }

    @Override
    @RequireMember
    public ImageAnalysisResponse findAnalysis(UUID householdId, UUID analysisId) {
        return repository.findById(analysisId)
                .filter(entity -> householdId.equals(entity.getHouseholdId()))
                .map(this::toHistoryResponse)
                .orElseThrow(() -> ResourceNotFoundException.of("image analysis", analysisId));
    }

    @Override
    @RequireMember
    public Page<ImageAnalysisResponse> findHistory(UUID householdId, RoomZone dominantZone, PhotoStatus photoStatus,
                                                   Boolean fallback, Pageable pageable) {
        return repository.findHistory(householdId, dominantZone, photoStatus, fallback, pageable)
                .map(this::toHistoryResponse);
    }

    private RoomAnalysisResult requestModel(MimeType mimeType, byte[] content) {
        try {
            return chatClient.prompt()
                    .user(user -> user
                            .text(USER_PROMPT)
                            .media(mimeType, new ByteArrayResource(content)))
                    .call()
                    .entity(RoomAnalysisResult.class);
        } catch (RuntimeException ex) {
            throw new ModelCallException(ex);
        }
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
