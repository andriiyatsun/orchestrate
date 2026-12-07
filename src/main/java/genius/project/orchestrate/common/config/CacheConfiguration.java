package genius.project.orchestrate.common.config;

import com.github.benmanes.caffeine.cache.Caffeine;
import genius.project.orchestrate.common.cache.CacheDefinition;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.support.SimpleCacheManager;
import org.springframework.cache.transaction.TransactionAwareCacheManagerProxy;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.List;

@Configuration(proxyBeanMethods = false)
@EnableCaching
class CacheConfiguration {

    @Bean
    CacheManager cacheManager(List<CacheDefinition> definitions) {
        SimpleCacheManager caches = new SimpleCacheManager();
        caches.setCaches(definitions.stream()
                .map(definition -> new CaffeineCache(definition.name(), Caffeine.newBuilder()
                        .maximumSize(definition.maximumSize())
                        .expireAfterWrite(definition.timeToLive())
                        .recordStats()
                        .build(), false))
                .toList());
        caches.initializeCaches();
        return new TransactionAwareCacheManagerProxy(caches);
    }
}
