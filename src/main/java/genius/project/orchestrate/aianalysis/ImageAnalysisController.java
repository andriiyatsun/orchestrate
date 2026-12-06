package genius.project.orchestrate.aianalysis;

import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import genius.project.orchestrate.common.exception.ValidationException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.responses.ApiResponses;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PagedModel;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.util.UUID;

@Tag(name = "AI-аналіз фото", description = "Аналіз фото кімнати мультимодальною моделлю та історія результатів")
@RestController
@RequestMapping("/api/v1/households/{householdId}/image-analyses")
public class ImageAnalysisController {

    private static final int MAX_FILE_NAME_LENGTH = 255;

    private final ImageAnalysisService imageAnalysisService;

    public ImageAnalysisController(ImageAnalysisService imageAnalysisService) {
        this.imageAnalysisService = imageAnalysisService;
    }

    @Operation(summary = "Проаналізувати фото кімнати",
            description = "Приймає JPEG, PNG або WebP. Тип визначається за вмістом файлу, а не за заголовком. "
                    + "Якщо модель недоступна, результат зберігається з fallback = true.")
    @ApiResponses({
            @ApiResponse(responseCode = "201", description = "Аналіз виконано і збережено в історії"),
            @ApiResponse(responseCode = "400", description = "Порожній файл або непідтримуваний формат "
                    + "(UNSUPPORTED_IMAGE_TYPE, EMPTY_FILE)",
                    content = @Content(mediaType = "application/problem+json")),
            @ApiResponse(responseCode = "401", description = "Користувач не автентифікований"),
            @ApiResponse(responseCode = "403", description = "Користувач не є учасником дому (ACCESS_DENIED)",
                    content = @Content(mediaType = "application/problem+json"))
    })
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageAnalysisResponse> analyzePhoto(
            @Parameter(description = "Ідентифікатор дому", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID householdId,
            @Schema(description = "Фото кімнати") @RequestParam("file") MultipartFile file) throws IOException {
        if (file.isEmpty()) {
            throw new ValidationException("EMPTY_FILE", "The uploaded file is empty");
        }
        byte[] content = file.getBytes();
        String contentType = detectImageType(content);
        if (contentType == null) {
            throw new ValidationException("UNSUPPORTED_IMAGE_TYPE", "Only JPEG, PNG and WebP images are supported");
        }

        ImageAnalysisResponse response = imageAnalysisService.analyzeRoomPhoto(
                householdId, fileName(file), contentType, content);
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Історія AI-аналізів",
            description = "Сторінка результатів, відсортована за часом створення (спочатку нові). "
                    + "Фільтри zone і photoStatus необов'язкові.")
    @ApiResponse(responseCode = "200", description = "Сторінка історії")
    @GetMapping
    public PagedModel<ImageAnalysisResponse> listHistory(
            @Parameter(description = "Ідентифікатор дому", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID householdId,
            @Schema(description = "Фільтр за зоною на фото", example = "KITCHEN")
            @RequestParam(required = false) RoomZone zone,
            @Schema(description = "Фільтр за придатністю фото", example = "USABLE")
            @RequestParam(required = false) PhotoStatus photoStatus,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return new PagedModel<>(imageAnalysisService.findHistory(householdId, zone, photoStatus, pageable));
    }

    private static String fileName(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "photo";
        }
        return name.length() > MAX_FILE_NAME_LENGTH ? name.substring(0, MAX_FILE_NAME_LENGTH) : name;
    }

    /**
     * Визначає тип зображення за сигнатурою (magic bytes). Повертає null, якщо формат не підтримується.
     */
    static String detectImageType(byte[] bytes) {
        if (bytes.length >= 3 && (bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8 && (bytes[2] & 0xFF) == 0xFF) {
            return MediaType.IMAGE_JPEG_VALUE;
        }
        if (bytes.length >= 8 && bytes[0] == (byte) 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') {
            return MediaType.IMAGE_PNG_VALUE;
        }
        if (bytes.length >= 12 && bytes[0] == 'R' && bytes[1] == 'I' && bytes[2] == 'F' && bytes[3] == 'F'
                && bytes[8] == 'W' && bytes[9] == 'E' && bytes[10] == 'B' && bytes[11] == 'P') {
            return "image/webp";
        }
        return null;
    }
}
