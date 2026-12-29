package com.ekjot.orderprocessing.filter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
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

    private static final String HEADER = "X-Request-Id";

    @Override
    protected void  doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain) throws ServletException, IOException{
        String requestId = request.getHeader(HEADER);
        if(requestId==null || !requestId.matches("[A-Za-z0-9-]{1,64}")){
            requestId = UUID.randomUUID().toString().substring(0,8);
        }

        MDC.put("requestId", requestId);
        response.setHeader(HEADER, requestId);
        try{
            chain.doFilter(request, response);
        } finally {
            MDC.remove("requestId");
        }


    }
}
