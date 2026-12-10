package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.aianalysis.dto.RoomAnalysisResult;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

@Component
class RoomAnalysisCache {

    static final String CACHE = "room-analyses";

    private final Cache analysisCache;

    RoomAnalysisCache(CacheManager cacheManager) {
        this.analysisCache = Objects.requireNonNull(cacheManager.getCache(CACHE), CACHE);
    }

    String keyOf(UUID householdId, byte[] content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
            return householdId + ":" + HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is not available", ex);
        }
    }

    Optional<RoomAnalysisResult> find(String key) {
        return Optional.ofNullable(analysisCache.get(key, RoomAnalysisResult.class));
    }

    void store(String key, RoomAnalysisResult result) {
        analysisCache.put(key, result);
    }
}
