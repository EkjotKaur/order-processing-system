package com.ekjot.orderprocessing.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.UUID;

@Component
@Order(Ordered.HIGHEST_PRECEDENCE)
public class RequestIdFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(RequestIdFilter.class);
    private static final String HEADER = "X-Request-Id";
    // Same name as %X{requestId} in the logging pattern in application.yaml
    static final String MDC_KEY = "requestId";

    @Override
    protected void  doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException{
        String requestId = request.getHeader(HEADER);
        if(requestId==null || !requestId.matches("[A-Za-z0-9-]{1,64}")){
            // 16 hex characters (64 bits), so two requests are very unlikely to share an id
            requestId = UUID.randomUUID().toString().replace("-", "").substring(0,16);
        }

        MDC.put(MDC_KEY, requestId);
        response.setHeader(HEADER, requestId);
        try{
            chain.doFilter(request, response);
        } catch (RuntimeException | ServletException | IOException e) {
            // Only exceptions that nothing handled reach here (the response will be a 500). The container logs them again
            // after this filter has finished, when the id is already gone, so log once here while it is still set.
            log.error("Unhandled exception for {} {}", request.getMethod(), request.getRequestURI(), e);
            throw e;
        } finally {
            MDC.remove(MDC_KEY);
        }


    }
}
