package genius.project.orchestrate.aianalysis;

import genius.project.orchestrate.aianalysis.dto.ImageAnalysisResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

public interface ImageAnalysisService {

    ImageAnalysisResponse analyzeRoomPhoto(UUID householdId, String fileName, byte[] content);

    /**
     * Історія аналізів дому з необов'язковими фільтрами. Параметр {@code null} означає «без фільтра».
     */
    ImageAnalysisResponse findAnalysis(UUID householdId, UUID analysisId);

    Page<ImageAnalysisResponse> findHistory(UUID householdId, RoomZone dominantZone, PhotoStatus photoStatus,
                                            Boolean fallback, Pageable pageable);
}
