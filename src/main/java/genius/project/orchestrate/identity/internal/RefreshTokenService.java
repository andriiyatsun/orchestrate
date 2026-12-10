package genius.project.orchestrate.identity.internal;

import genius.project.orchestrate.common.exception.UnauthorizedException;
import genius.project.orchestrate.identity.RefreshTokens;
import genius.project.orchestrate.user.UserPrincipal;
import genius.project.orchestrate.user.client.UserClient;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Видача, ротація й відкликання refresh-токенів.
 * <p>Кожне оновлення відкликає використаний токен і видає новий. Повторне пред'явлення вже
 * відкликаного токена означає, що його скопіювали: тоді відкликаються всі токени користувача.
 */
@Service
public class RefreshTokenService implements RefreshTokens {

    private static final Logger log = LoggerFactory.getLogger(RefreshTokenService.class);
    private static final int TOKEN_BYTES = 32;

    private final RefreshTokenStore store;
    private final UserClient userClient;
    private final Clock clock;
    private final Duration lifetime;
    private final SecureRandom random = new SecureRandom();

    RefreshTokenService(RefreshTokenStore store,
                        UserClient userClient,
                        Clock clock,
                        @Value("${security.jwt.refresh-expiration-days:14}") long lifetimeDays) {
        this.store = store;
        this.userClient = userClient;
        this.clock = clock;
        this.lifetime = Duration.ofDays(lifetimeDays);
    }

    @Override
    public Duration lifetime() {
        return lifetime;
    }

    @Override
    @Transactional
    public String issue(UUID userId) {
        return issueToken(userId);
    }

    private String issueToken(UUID userId) {
        Instant now = clock.instant();
        store.deleteExpiredOf(userId, now);
        byte[] bytes = new byte[TOKEN_BYTES];
        random.nextBytes(bytes);
        String token = Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
        store.insert(UUID.randomUUID(), userId, hash(token), now, now.plus(lifetime));
        return token;
    }

    @Override
    @Transactional(noRollbackFor = UnauthorizedException.class)
    public Rotation rotate(String token) {
        Instant now = clock.instant();
        RefreshTokenStore.StoredRefreshToken stored = store.findForUpdate(hash(token))
                .orElseThrow(RefreshTokenService::invalid);
        if (stored.revokedAt() != null) {
            int revoked = store.revokeAllOf(stored.userId(), now);
            log.warn("Revoked refresh token presented again: userId={}, revokedTokens={}", stored.userId(), revoked);
            throw invalid();
        }
        if (!stored.isUsable(now)) {
            throw invalid();
        }
        store.revoke(stored.id(), now);
        UserPrincipal principal = userClient.findActivePrincipal(stored.userId())
                .orElseThrow(RefreshTokenService::invalid);
        return new Rotation(principal, issueToken(principal.getId()));
    }

    @Override
    @Transactional
    public void revoke(String token) {
        store.findForUpdate(hash(token))
                .ifPresent(stored -> store.revoke(stored.id(), clock.instant()));
    }

    @Transactional
    public void revokeAllOf(UUID userId) {
        store.revokeAllOf(userId, clock.instant());
    }

    private static UnauthorizedException invalid() {
        return new UnauthorizedException(INVALID_REFRESH_TOKEN, "The refresh token is invalid, expired or revoked.");
    }

    static String hash(String token) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(token.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }
}
