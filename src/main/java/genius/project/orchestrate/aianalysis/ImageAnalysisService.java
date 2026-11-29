package genius.project.orchestrate.aianalysis;

import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;

public interface ImageAnalysisService {

    /**
     * Надсилає фото кімнати в мультимодальну модель, зберігає результат в історії та повертає його.
     *
     * @param fileName    назва файлу, як її передав клієнт
     * @param contentType MIME-тип зображення, наприклад image/jpeg
     * @param content     байти зображення; не може бути порожнім
     */
    ImageAnalysisResponse analyzeRoomPhoto(String fileName, String contentType, byte[] content);
}
