package genius.project.orchestrate.swap.internal.persistence;

import genius.project.orchestrate.swap.internal.domain.SwapRequest;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.MappingTarget;
import org.mapstruct.ReportingPolicy;

/**
 * MapStruct-мапер запитів на обмін між доменом і JPA-сутністю.
 * <p>{@code applyMutableTerms} змінює лише умови обміну та статус керованої сутності; службові поля
 * (ідентифікатори, дата створення, версія) не перезаписуються — версію контролює Hibernate.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
interface SwapRequestPersistenceMapper {

    SwapRequest toDomain(SwapRequestEntity entity);

    SwapRequestEntity toEntity(SwapRequest request);

    @Mapping(target = "id", ignore = true)
    @Mapping(target = "choreId", ignore = true)
    @Mapping(target = "initiatorUserId", ignore = true)
    @Mapping(target = "receiverUserId", ignore = true)
    @Mapping(target = "createdAt", ignore = true)
    @Mapping(target = "version", ignore = true)
    void applyMutableTerms(SwapRequest request, @MappingTarget SwapRequestEntity entity);
}
