package genius.project.orchestrate.aianalysis;

import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

public interface ImageAnalysisService {

    /**
     * Надсилає фото кімнати в мультимодальну модель, зберігає результат в історії та повертає його.
     * Якщо модель недоступна або повернула некоректну відповідь, зберігається резервний результат
     * з позначкою fallback = true.
     *
     * @param fileName    назва файлу, як її передав клієнт
     * @param contentType MIME-тип зображення, наприклад image/jpeg
     * @param content     байти зображення; не може бути порожнім
     */
    ImageAnalysisResponse analyzeRoomPhoto(String fileName, String contentType, byte[] content);

    /**
     * Історія аналізів з необов'язковими фільтрами. Параметр {@code null} означає «без фільтра».
     */
    Page<ImageAnalysisResponse> findHistory(RoomZone dominantZone, PhotoStatus photoStatus, Pageable pageable);
}
