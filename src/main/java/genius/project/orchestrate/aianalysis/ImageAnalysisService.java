package genius.project.orchestrate.aianalysis;

import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface ImageAnalysisService {

    /**
     * Надсилає фото кімнати в мультимодальну модель, зберігає результат в історії та повертає його.
     * Якщо модель недоступна або повернула некоректну відповідь, зберігається резервний результат
     * з позначкою fallback = true.
     *
     * @param householdId дім, в історії якого зберігається результат
     * @param fileName    назва файлу, як її передав клієнт
     * @param contentType MIME-тип зображення, наприклад image/jpeg
     * @param content     байти зображення; не може бути порожнім
     */
    ImageAnalysisResponse analyzeRoomPhoto(UUID householdId, String fileName, String contentType, byte[] content);

    /**
     * Історія аналізів дому з необов'язковими фільтрами. Параметр {@code null} означає «без фільтра».
     */
    Page<ImageAnalysisResponse> findHistory(UUID householdId, RoomZone dominantZone, PhotoStatus photoStatus, Pageable pageable);
}
