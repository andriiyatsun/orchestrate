package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface SpringDataImageAnalysisRepository extends JpaRepository<ImageAnalysisEntity, UUID> {

    Page<ImageAnalysisEntity> findByHouseholdId(UUID householdId, Pageable pageable);

    Page<ImageAnalysisEntity> findByHouseholdIdAndDominantZone(UUID householdId, RoomZone dominantZone,
                                                               Pageable pageable);

    Page<ImageAnalysisEntity> findByHouseholdIdAndPhotoStatus(UUID householdId, PhotoStatus photoStatus,
                                                              Pageable pageable);

    Page<ImageAnalysisEntity> findByHouseholdIdAndDominantZoneAndPhotoStatus(UUID householdId,
                                                                             RoomZone dominantZone,
                                                                             PhotoStatus photoStatus,
                                                                             Pageable pageable);
}
