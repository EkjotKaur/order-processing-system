package com.ekjot.orderprocessing.config;

import org.springframework.boot.cache.autoconfigure.RedisCacheManagerBuilderCustomizer;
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
public class CacheConfig {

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

    // Each cache can have its own expiry: rarely changing data lives longer, often changing data shorter
    @Bean
    public RedisCacheManagerBuilderCustomizer cacheExpiries(RedisCacheConfiguration defaults) {
        return builder -> builder
                .withCacheConfiguration("product", defaults.entryTtl(Duration.ofHours(1)))
                .withCacheConfiguration("shipment", defaults.entryTtl(Duration.ofSeconds(60)))
                .withCacheConfiguration("order", defaults.entryTtl(Duration.ofSeconds(60)))
                .withCacheConfiguration("inStock", defaults.entryTtl(Duration.ofSeconds(30)));
    }
}
