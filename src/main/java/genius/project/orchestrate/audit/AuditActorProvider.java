package genius.project.orchestrate.audit;

import java.util.Optional;
import java.util.UUID;

/**
 * Хто виконує аудовану операцію. Реалізує модуль автентифікації, тож {@code audit} від нього не залежить
 * і {@code @AuditAction} можна ставити в будь-якому модулі.
 */
public interface AuditActorProvider {

    Optional<UUID> currentActorId();
}
