package genius.project.orchestrate.common.cache;

import java.time.Duration;

public record CacheDefinition(String name, long maximumSize, Duration timeToLive) {
}
