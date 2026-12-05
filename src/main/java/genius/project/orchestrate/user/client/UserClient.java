package genius.project.orchestrate.user.client;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;

public interface UserClient {

    boolean existsById(UUID userId);

    Map<UUID, String> displayNamesOf(Collection<UUID> userIds);
}
