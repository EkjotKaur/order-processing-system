package com.ekjot.orderprocessing.gateway;

import com.ekjot.orderprocessing.exception.PaymentGatewayException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

// Stands in for an outside payment company, so we can make it slow or broken on purpose.
// It has no protection of its own: the timeout, retry and circuit breaker are in PaymentGatewayClient.
@Component
public class FakePaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(FakePaymentGateway.class);

    private final Duration delay;
    private final boolean fail;
    private final int failFirstCalls;
    private final AtomicInteger callCount = new AtomicInteger();
    // Idempotency: the same order id always gets the same transaction id, so a retry never makes a second payment
    private final Map<Long, String> transactions = new ConcurrentHashMap<>();

    public FakePaymentGateway(@Value("${payment-gateway.delay:0ms}") Duration delay,
                              @Value("${payment-gateway.fail:false}") boolean fail,
                              @Value("${payment-gateway.fail-first-calls:0}") int failFirstCalls){
        this.delay = delay;
        this.fail = fail;
        this.failFirstCalls = failFirstCalls;
    }

    // The pretend remote call
    public String callGateway(Long orderId) throws InterruptedException {
        log.info("Calling payment gateway for order {}", orderId);
        Thread.sleep(delay);
        if(fail || callCount.incrementAndGet() <= failFirstCalls){
            throw new PaymentGatewayException(orderId);
        }
        return transactions.computeIfAbsent(orderId, id -> "PAY-" + UUID.randomUUID());
    }
}
