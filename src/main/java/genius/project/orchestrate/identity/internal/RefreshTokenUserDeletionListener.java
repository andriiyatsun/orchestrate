package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.user.UserDeletionRequested;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * Відкликає refresh-токени користувача в транзакції його видалення.
 */
@Component
class RefreshTokenUserDeletionListener {

    private final RefreshTokenService refreshTokenService;

    RefreshTokenUserDeletionListener(RefreshTokenService refreshTokenService) {
        this.refreshTokenService = refreshTokenService;
    }

    @EventListener
    void on(UserDeletionRequested event) {
        refreshTokenService.revokeAllOf(event.userId());
    }
}
