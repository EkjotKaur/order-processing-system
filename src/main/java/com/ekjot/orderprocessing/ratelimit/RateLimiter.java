package com.ekjot.orderprocessing.ratelimit;

import com.ekjot.orderprocessing.config.RateLimitProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

@Component
public class RateLimiter {
    private final StringRedisTemplate redis;
    private final RateLimitProperties properties;

    private static final Logger log = LoggerFactory.getLogger(RateLimiter.class);

    public RateLimiter(StringRedisTemplate redis, RateLimitProperties properties){
        this.redis = redis;
        this.properties = properties;
    }

    public boolean isAllowed(String userId, String ruleName){
        RateLimitProperties.Rule rule = properties.ruleFor(ruleName);
        long windowSeconds = rule.window().getSeconds();
        long windowNumber = (System.currentTimeMillis() / 1000) / windowSeconds;
        String key = "rate:" + ruleName + ":" + userId + ":" + windowNumber;

        try{
            // Create the counter together with its TTL, so a key can never be left without one
            redis.opsForValue().setIfAbsent(key, "0", rule.window());
            Long count = redis.opsForValue().increment(key);
            return count <= rule.requests();
        } catch(Exception e){
            log.warn("Rate limit check failed, allowing request: {}", e.getMessage());
            return true;
        }


    }
}
