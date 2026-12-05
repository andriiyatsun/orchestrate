package genius.project.orchestrate.user.internal.persistence;

import genius.project.orchestrate.user.internal.domain.User;
import genius.project.orchestrate.user.internal.domain.UserCredentials;
import org.mapstruct.Mapper;
import org.mapstruct.ReportingPolicy;

/**
 * MapStruct-мапер модуля {@code user} між доменними об'єктами та JPA-сутністю {@link UserEntity}.
 * <p>Профіль користувача й облікові дані генеруються MapStruct. Створення сутності виконується
 * {@code default}-методом: у {@link UserEntity} кілька конструкторів, і для нового користувача
 * потрібен саме той, що не чіпає хеш пароля та роль.
 */
@Mapper(componentModel = "spring", unmappedTargetPolicy = ReportingPolicy.ERROR)
public interface UserPersistenceMapper {

    /** Профіль користувача без облікових даних. */
    User toDomain(UserEntity entity);

    /** Облікові дані для автентифікації: хеш пароля, прапорець блокування та роль. */
    UserCredentials toCredentials(UserEntity entity);

    /**
     * Профіль у сутність: пароль і роль не переносяться (ними керують окремі сценарії), а позначка
     * видалення переноситься як є.
     */
    default UserEntity toEntity(User user) {
        UserEntity entity = new UserEntity(user.id(), user.displayName(), user.email(), user.createdAt());
        entity.setDeletedAt(user.deletedAt());
        return entity;
    }
}
