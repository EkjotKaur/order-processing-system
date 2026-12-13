package com.ekjot.orderprocessing.ratelimit;

import com.ekjot.orderprocessing.config.RateLimitProperties;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

@Component
public class RateLimitInterceptor implements HandlerInterceptor {
    private final RateLimiter rateLimiter;
    private final RateLimitProperties properties;

    public RateLimitInterceptor(RateLimiter rateLimiter, RateLimitProperties properties){
        this.rateLimiter = rateLimiter;
        this.properties = properties;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception{
        if(!properties.enabled()) {
            return true;
        }

        String userId = request.getHeader("X-Customer-Id");
        if(userId==null || userId.isBlank()){
            userId = request.getRemoteAddr();
        }

        if(rateLimiter.isAllowed(userId, "default")) {
            return true;
        }

        response.setStatus(HttpStatus.TOO_MANY_REQUESTS.value());
        response.getWriter().write("Too many requests, please try again later.");
        return false;
    }


}
