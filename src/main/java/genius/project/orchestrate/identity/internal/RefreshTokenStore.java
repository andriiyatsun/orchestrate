package genius.project.orchestrate.identity.internal;

import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

/**
 * Зберігання refresh-токенів. У БД лежить лише SHA-256 від токена, тож витік таблиці не дає
 * готових токенів.
 */
@Repository
class RefreshTokenStore {

    private final JdbcClient jdbc;

    RefreshTokenStore(JdbcClient jdbc) {
        this.jdbc = jdbc;
    }

    void insert(UUID id, UUID userId, String tokenHash, Instant createdAt, Instant expiresAt) {
        jdbc.sql("""
                        insert into refresh_tokens (id, user_id, token_hash, created_at, expires_at)
                        values (?, ?, ?, ?, ?)
                        """)
                .params(id, userId, tokenHash, Timestamp.from(createdAt), Timestamp.from(expiresAt))
                .update();
    }

    Optional<StoredRefreshToken> findForUpdate(String tokenHash) {
        return jdbc.sql("""
                        select id, user_id, expires_at, revoked_at
                        from refresh_tokens
                        where token_hash = ?
                        for update
                        """)
                .param(tokenHash)
                .query((rs, rowNum) -> new StoredRefreshToken(
                        rs.getObject("id", UUID.class),
                        rs.getObject("user_id", UUID.class),
                        rs.getTimestamp("expires_at").toInstant(),
                        rs.getTimestamp("revoked_at") == null ? null : rs.getTimestamp("revoked_at").toInstant()))
                .optional();
    }

    void revoke(UUID id, Instant revokedAt) {
        jdbc.sql("update refresh_tokens set revoked_at = ? where id = ? and revoked_at is null")
                .params(Timestamp.from(revokedAt), id)
                .update();
    }

    int revokeAllOf(UUID userId, Instant revokedAt) {
        return jdbc.sql("update refresh_tokens set revoked_at = ? where user_id = ? and revoked_at is null")
                .params(Timestamp.from(revokedAt), userId)
                .update();
    }

    int deleteExpiredOf(UUID userId, Instant now) {
        return jdbc.sql("delete from refresh_tokens where user_id = ? and expires_at <= ?")
                .params(userId, Timestamp.from(now))
                .update();
    }

    record StoredRefreshToken(UUID id, UUID userId, Instant expiresAt, Instant revokedAt) {

        boolean isUsable(Instant now) {
            return revokedAt == null && expiresAt.isAfter(now);
        }
    }
}
