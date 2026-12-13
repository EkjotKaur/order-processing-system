package com.ekjot.orderprocessing.ratelimit;

import com.ekjot.orderprocessing.config.RateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {
    private final RateLimiter rateLimiter;
    private final RateLimitProperties properties;

    public RateLimitInterceptor(RateLimiter rateLimiter, RateLimitProperties properties){
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    private String ruleNameFor(HttpServletRequest request) {
        // the mapping that matched, e.g. "/orders/{id}/cancel", not "/orders/25/cancel"
        String path = (String) request.getAttribute(HandlerMapping.BEST_MATCHING_PATTERN_ATTRIBUTE);

        return switch (request.getMethod() + " " + path) {
            case "POST /customers" -> "register-customer";
            case "POST /orders" -> "create-order";
            case "GET /orders/{id}" -> "fetch-order";
            case "POST /orders/{id}/cancel" -> "cancel-order";
            case "POST /payments" -> "payment";
            case "GET /shipments/order/{orderId}" -> "fetch-tracking";
            default -> "default";
        };
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception{
        if(!properties.enabled()) {
            return true;
        }

        String userId = request.getHeader("X-Customer-Id");
        String ruleName = ruleNameFor(request);

        if(ruleName.equals("register-customer") || userId==null || userId.isBlank()){
            userId = request.getRemoteAddr();
        }

        if(rateLimiter.isAllowed(userId, ruleName)) {
            return true;
        }

        long window = properties.ruleFor(ruleName).window().getSeconds();
        long wait = window - (System.currentTimeMillis() / 1000) % window;
        response.setHeader("Retry-After", String.valueOf(wait));

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.getWriter().write("Too many requests, please try again later.");
        return false;
    }


}
