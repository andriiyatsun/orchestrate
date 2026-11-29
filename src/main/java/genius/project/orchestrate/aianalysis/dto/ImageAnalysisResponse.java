package genius.project.orchestrate.aianalysis.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.time.Instant;
import java.util.UUID;

@Schema(description = "Запис в історії AI-аналізів зображень")
public record ImageAnalysisResponse(

        @Schema(description = "Ідентифікатор запису", example = "c0a8f3d2-6b1e-4f9a-9d3c-5e7b8a1f2c4d")
        UUID id,

        @Schema(description = "Назва завантаженого файлу", example = "kitchen.jpg")
        String fileName,

        @Schema(description = "Тип вмісту файлу", example = "image/jpeg")
        String contentType,

        @Schema(description = "Структурований результат аналізу")
        RoomAnalysisResult result,

        @Schema(description = "Модель, яка виконала аналіз", example = "gemini-2.5-flash")
        String model,

        @Schema(description = "true, якщо результат узято з резервного значення, а не від моделі", example = "false")
        boolean fallback,

        @Schema(description = "Час обробки в мілісекундах", example = "2310")
        long processingTimeMs,

        @Schema(description = "Момент збереження запису", example = "2026-11-29T15:00:00Z")
        Instant createdAt
) {
}
