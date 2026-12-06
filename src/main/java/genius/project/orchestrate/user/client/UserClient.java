package genius.project.orchestrate.user.client;

import genius.project.orchestrate.user.UserAccountSummary;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.UserRole;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

public interface UserClient {

    boolean existsById(UUID userId);

    Map<UUID, String> displayNamesOf(Collection<UUID> userIds);

    /** Принципал користувача, який може входити: не видалений і не вимкнений; без хешу пароля. */
    Optional<UserPrincipal> findActivePrincipal(UUID userId);

    Optional<UserRole> roleOf(UUID userId);

    UserAccountSummary accountOf(UUID userId);
}
