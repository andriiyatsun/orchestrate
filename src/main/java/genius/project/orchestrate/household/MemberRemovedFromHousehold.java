package genius.project.orchestrate.household;

import java.util.UUID;

/**
 * Подія: користувач більше не учасник домогосподарства — вийшов сам або його видалив адміністратор.
 * <p>Публікується в транзакції видалення членства. Модулі {@code chore} і {@code swap} слухають її
 * синхронно й прибирають дані, які інакше лишились би в ротації та запитах на обмін.
 * Не публікується, коли видаляється весь дім.
 */
public record MemberRemovedFromHousehold(UUID householdId, UUID userId) {
}