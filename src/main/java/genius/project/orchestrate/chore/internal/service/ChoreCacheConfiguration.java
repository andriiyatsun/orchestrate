package genius.project.orchestrate.chore.internal.service;

import genius.project.orchestrate.common.cache.CacheDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.time.Duration;

@Configuration(proxyBeanMethods = false)
class ChoreCacheConfiguration {

    @Bean
    CacheDefinition choreHouseholdsCache() {
        return new CacheDefinition(ChoreHouseholdIndex.CACHE, 10_000, Duration.ofHours(1));
    }
}
