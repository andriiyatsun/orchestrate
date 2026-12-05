package genius.project.orchestrate.user;

import genius.project.orchestrate.user.client.UserClient;
import genius.project.orchestrate.user.dto.UserResponse;

import java.util.List;
import java.util.UUID;

/**
 * Керування обліковими записами: створення, профіль, пароль і видалення (анонімізація).
 * <p>Сервіс повертає ті самі DTO, що й контролери: перетворення домену у відповідь виконується тут
 * ({@code UserDtoMapper}), тому контролери лише повертають готові об'єкти.
 * <p>Видалення — не фізичне: користувач лишається в БД, щоб історія виконань і обмінів залишалась
 * читабельною, але вхід для нього закритий і в списку користувачів він не показується.
 */
public interface UserService extends UserClient {

    UserResponse createUser(String displayName, String email, String rawPassword);

    /** Змінює ім'я та email; новий email не може належати іншому користувачу. */
    UserResponse updateUser(UUID userId, String displayName, String email);

    /** Змінює пароль користувача після перевірки старого пароля. */
    void changePassword(UUID userId, String oldPassword, String newPassword);

    /**
     * Анонімізує користувача: публікує {@link UserDeletionRequested}, щоб модуль {@code household}
     * прибрав його з домів, потім очищає персональні дані й хеш пароля.
     */
    void deleteUser(UUID userId);

    /** Профіль користувача; для видаленого — анонімізовані дані, бо історія потребує імені. */
    UserResponse getUser(UUID userId);

    /** Активні користувачі; видалені не показуються. */
    List<UserResponse> listUsers();
}