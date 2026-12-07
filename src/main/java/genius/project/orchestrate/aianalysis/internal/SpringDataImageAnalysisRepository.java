package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.PhotoStatus;
import genius.project.orchestrate.aianalysis.RoomZone;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

public interface SpringDataImageAnalysisRepository
        extends JpaRepository<ImageAnalysisEntity, UUID>, JpaSpecificationExecutor<ImageAnalysisEntity> {

    default Page<ImageAnalysisEntity> findHistory(UUID householdId, RoomZone dominantZone, PhotoStatus photoStatus,
                                                  Boolean fallback, Pageable pageable) {
        Specification<ImageAnalysisEntity> filter = (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            predicates.add(builder.equal(root.get("householdId"), householdId));
            if (dominantZone != null) {
                predicates.add(builder.equal(root.get("dominantZone"), dominantZone));
            }
            if (photoStatus != null) {
                predicates.add(builder.equal(root.get("photoStatus"), photoStatus));
            }
            if (fallback != null) {
                predicates.add(builder.equal(root.get("fallback"), fallback));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
        return findAll(filter, pageable);
    }
}
