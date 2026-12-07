package genius.project.orchestrate.aianalysis.rest;

import genius.project.orchestrate.aianalysis.ImageAnalysisService;
import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;

import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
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
            @ApiResponse(responseCode = "403", description = "Користувач не є учасником дому (ACCESS_DENIED)",
                    content = @Content(mediaType = "application/problem+json")),
            @ApiResponse(responseCode = "413", description = "Файл більший за дозволений розмір (PAYLOAD_TOO_LARGE)",
                    content = @Content(mediaType = "application/problem+json")),
            @ApiResponse(responseCode = "503", description = "Забагато одночасних аналізів (AI_ANALYSIS_BUSY)",
                    content = @Content(mediaType = "application/problem+json"))
    })
    @PostMapping(consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<ImageAnalysisResponse> analyzePhoto(
            @Parameter(description = "Ідентифікатор дому", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID householdId,
            @Schema(description = "Фото кімнати") @RequestParam("file") MultipartFile file) throws IOException {
        ImageAnalysisResponse response = imageAnalysisService.analyzeRoomPhoto(
                householdId, fileName(file), file.getBytes());
        return ResponseEntity.status(HttpStatus.CREATED).body(response);
    }

    @Operation(summary = "Історія AI-аналізів",
            description = "Сторінка результатів, відсортована за часом створення (спочатку нові). "
                    + "Фільтри zone, photoStatus і fallback необов'язкові.")
    @ApiResponse(responseCode = "200", description = "Сторінка історії")
    @GetMapping
    public PagedModel<ImageAnalysisResponse> listHistory(
            @Parameter(description = "Ідентифікатор дому", example = "3fa85f64-5717-4562-b3fc-2c963f66afa6")
            @PathVariable UUID householdId,
            @Schema(description = "Фільтр за зоною на фото", example = "KITCHEN")
            @RequestParam(required = false) RoomZone zone,
            @Schema(description = "Фільтр за придатністю фото", example = "USABLE")
            @RequestParam(required = false) PhotoStatus photoStatus,
            @Schema(description = "Фільтр за резервним результатом: true лише збої моделі", example = "false")
            @RequestParam(required = false) Boolean fallback,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return new PagedModel<>(imageAnalysisService.findHistory(householdId, zone, photoStatus, fallback, pageable));
    }

    private static String fileName(MultipartFile file) {
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) {
            return "photo";
        }
        return name.length() > MAX_FILE_NAME_LENGTH ? name.substring(0, MAX_FILE_NAME_LENGTH) : name;
    }
}
