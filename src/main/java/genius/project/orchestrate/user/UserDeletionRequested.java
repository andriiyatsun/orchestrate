package genius.project.orchestrate.user;

import java.util.UUID;

/**
 * Подія: користувача видаляють (анонімізують). Публікується в транзакції видалення.
 * <p>Модуль {@code household} слухає її синхронно й прибирає користувача з усіх домів: вихід зі
 * звичайного дому, видалення дому, де він єдиний учасник, або відмова, якщо він власник із іншими
 * учасниками. Модуль {@code user} про {@code household} не знає.
 */
public record UserDeletionRequested(UUID userId) {
}