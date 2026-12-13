package com.ekjot.orderprocessing.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;
import java.util.Map;

// Reads the `rate-limit` section of application.yaml
@ConfigurationProperties(prefix = "rate-limit")
public record RateLimitProperties(boolean enabled, Rule defaultRule, Map<String, Rule> rules) {

    // At most `requests` calls per user within `window`
    public record Rule(int requests, Duration window) {
    }

    // The rule for a named action, or the default rule if that action has none
    public Rule ruleFor(String name) {
        return rules.getOrDefault(name, defaultRule);
    }
}
