package com.ekjot.orderprocessing.config;

import com.ekjot.orderprocessing.ratelimit.RateLimitInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
@EnableConfigurationProperties(RateLimitProperties.class)
public class RateLimitConfig implements WebMvcConfigurer {
    private final RateLimitInterceptor interceptor;
    private static final Logger log = LoggerFactory.getLogger(RateLimitConfig.class);

    public RateLimitConfig(RateLimitProperties properties, RateLimitInterceptor interceptor) {
        this.interceptor = interceptor;
        log.info("Rate limiting enabled={} default={} rules={}", properties.enabled(), properties.defaultRule(), properties.rules());
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry){
        registry.addInterceptor(interceptor);
    }

}
