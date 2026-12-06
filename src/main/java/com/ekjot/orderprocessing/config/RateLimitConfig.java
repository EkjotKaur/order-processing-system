package com.ekjot.orderprocessing.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig {

    private static final Logger log = LoggerFactory.getLogger(RateLimitConfig.class);

    public RateLimitConfig(RateLimitProperties properties) {
        log.info("Rate limiting enabled={} default={} rules={}", properties.enabled(), properties.defaultRule(), properties.rules());
    }
}
