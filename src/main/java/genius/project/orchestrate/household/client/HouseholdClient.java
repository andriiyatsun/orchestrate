package genius.project.orchestrate.household.client;

import genius.project.orchestrate.household.MembershipPermission;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface HouseholdClient {

    boolean isMember(UUID householdId, UUID userId);

    boolean hasPermission(UUID householdId, UUID userId, MembershipPermission permission);

    /**
     * Ідентифікатори всіх поточних мешканців дому. Використовується статистикою модуля {@code chore}:
     * у відповіді мають бути присутні всі мешканці, навіть із нульовою кількістю виконань.
     */
    List<UUID> memberIdsOf(UUID householdId);

    Optional<ActiveInvitationCode> activeInvitationCode(UUID householdId);
}
