package com.ekjot.orderprocessing.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
import org.springframework.cache.Cache;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.cache.RedisCacheConfiguration;
import org.springframework.data.redis.serializer.GenericJacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.RedisSerializationContext;
import tools.jackson.databind.jsontype.BasicPolymorphicTypeValidator;
import tools.jackson.databind.jsontype.PolymorphicTypeValidator;

import java.time.Duration;

@Configuration
@EnableCaching
public class CacheConfig implements CachingConfigurer {

    private static final Logger log = LoggerFactory.getLogger(CacheConfig.class);

    // Default expiry for every cache; individual caches can override it later
    private static final Duration DEFAULT_TTL = Duration.ofMinutes(10);

    @Bean
    public RedisCacheConfiguration redisCacheConfiguration() {
        // Values are stored as readable JSON with the class name, and only our own DTOs and a few JDK types may be read back
        PolymorphicTypeValidator validator = BasicPolymorphicTypeValidator.builder()
                .allowIfSubType("com.ekjot.orderprocessing.dto.")
                .allowIfSubType("com.ekjot.orderprocessing.enums.")
                .allowIfSubType("java.math.")
                .allowIfSubType("java.time.")
                .allowIfSubType("java.util.")
                .build();

        GenericJacksonJsonRedisSerializer serializer = GenericJacksonJsonRedisSerializer.builder()
                .enableDefaultTyping(validator)
                .build();

        return RedisCacheConfiguration.defaultCacheConfig()
                .entryTtl(DEFAULT_TTL)
                .disableCachingNullValues()
                .serializeValuesWith(RedisSerializationContext.SerializationPair.fromSerializer(serializer));
    }

    // If Redis fails, log it and carry on: a failed cache read counts as a miss (the method runs and reads the database),
    // and a failed write or clear never breaks the request.
    @Override
    public CacheErrorHandler errorHandler() {
        return new CacheErrorHandler() {
            @Override
            public void handleCacheGetError(RuntimeException e, Cache cache, Object key) {
                log.warn("Cache read failed, using the database: cache={} key={} error={}", cache.getName(), key, e.getMessage());
            }

            @Override
            public void handleCachePutError(RuntimeException e, Cache cache, Object key, Object value) {
                log.warn("Cache write failed: cache={} key={} error={}", cache.getName(), key, e.getMessage());
            }

            @Override
            public void handleCacheEvictError(RuntimeException e, Cache cache, Object key) {
                log.warn("Cache clear failed (entry may be stale until it expires): cache={} key={} error={}", cache.getName(), key, e.getMessage());
            }

            @Override
            public void handleCacheClearError(RuntimeException e, Cache cache) {
                log.warn("Cache clear-all failed: cache={} error={}", cache.getName(), e.getMessage());
            }
        };
    }

    // Each cache can have its own expiry: rarely changing data lives longer, often changing data shorter
    @Bean
    public RedisCacheManagerBuilderCustomizer cacheExpiries(RedisCacheConfiguration defaults) {
        return builder -> builder
                // Cache writes and clears wait until the database transaction has committed (and are skipped if it rolls back).
                // Otherwise a reader could cache the old row between the clear and the commit and keep serving it.
                .transactionAware()
                .withCacheConfiguration("product", defaults.entryTtl(Duration.ofHours(1)))
                .withCacheConfiguration("shipment", defaults.entryTtl(Duration.ofSeconds(60)))
                .withCacheConfiguration("order", defaults.entryTtl(Duration.ofSeconds(60)))
                .withCacheConfiguration("inStock", defaults.entryTtl(Duration.ofSeconds(30)));
    }
}
