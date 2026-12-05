package genius.project.orchestrate.household.internal.persistence;

import genius.project.orchestrate.household.internal.domain.Household;
import genius.project.orchestrate.household.internal.domain.InvitationCode;
import genius.project.orchestrate.household.internal.domain.Membership;
import org.mapstruct.Mapper;
import org.mapstruct.Mapping;
import org.mapstruct.ReportingPolicy;

/**
 * MapStruct-мапер модуля {@code household} між JPA-сутностями та доменними об'єктами.
 * <p>Нетривіальні частини — складений ключ членства та посилання коду запрошення на дім — описані
 * явними {@code @Mapping}: складений ключ розкладається на {@code householdId} і {@code userId},
 * а {@code householdId} коду читається з проксі дому без ініціалізації. Методи-копії записів
 * ({@code withOwner}, {@code withPermissions}) не є властивостями цілі, тому ігноруються.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface HouseholdPersistenceMapper {

    /** Дім: ідентифікатор, назва, власник і дата створення. */
    @Mapping(target = "withOwner", ignore = true)
    @Mapping(target = "withName", ignore = true)
    Household toDomain(HouseholdEntity entity);

    /** Членство: складений ключ {@code (household_id, user_id)} розкладається на два поля. */
    @Mapping(target = "householdId", source = "id.householdId")
    @Mapping(target = "userId", source = "id.userId")
    @Mapping(target = "withPermissions", ignore = true)
    Membership toDomain(MembershipEntity entity);

    /** Код запрошення: дім читається через проксі, тому {@code getId()} не ініціалізує сутність. */
    @Mapping(target = "householdId", source = "household.id")
    InvitationCode toDomain(InvitationCodeEntity entity);
}