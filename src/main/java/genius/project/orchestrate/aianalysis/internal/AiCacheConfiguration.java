package genius.project.orchestrate.aianalysis.internal;

import genius.project.orchestrate.common.cache.CacheDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
class AiCacheConfiguration {

    @Bean
    CacheDefinition roomAnalysesCache() {
        return new CacheDefinition(RoomAnalysisCache.CACHE, 200, Duration.ofHours(24));
    }
}
