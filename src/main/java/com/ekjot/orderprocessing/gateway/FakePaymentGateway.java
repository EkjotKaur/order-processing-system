package com.ekjot.orderprocessing.gateway;

import com.ekjot.orderprocessing.exception.PaymentGatewayException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;

// Stands in for an outside payment company, so we can make it slow or broken on purpose
@Component
public class FakePaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(FakePaymentGateway.class);

    private final Duration delay;
    private final boolean fail;
    private final Duration timeout;
    private final int failFirstCalls;
    private final AtomicInteger callCount = new AtomicInteger();
    // Idempotency: the same order id always gets the same transaction id, so a retry never makes a second payment
    private final Map<Long, String> transactions = new ConcurrentHashMap<>();
    // Each gateway call runs on its own thread, so the request thread can stop waiting for it
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public FakePaymentGateway(@Value("${payment-gateway.delay:0ms}") Duration delay,
                              @Value("${payment-gateway.fail:false}") boolean fail,
                              @Value("${payment-gateway.timeout:2s}") Duration timeout,
                              @Value("${payment-gateway.fail-first-calls:0}") int failFirstCalls){
        this.delay = delay;
        this.fail = fail;
        this.timeout = timeout;
        this.failFirstCalls = failFirstCalls;
    }

    // Retry is the outer layer: it tries up to max-attempts times, each try passing through the circuit breaker.
    // The fallback sits here, so it only runs once all tries are used up (or the circuit is open).
    @Retry(name = "paymentGateway", fallbackMethod = "paymentFallback")
    @CircuitBreaker(name = "paymentGateway")
    public String startPayment(Long orderId, BigDecimal amount){
        Future<String> call = executor.submit(() -> callGateway(orderId));
        try {
            return call.get(timeout.toMillis(), TimeUnit.MILLISECONDS);
        } catch (TimeoutException e) {
            call.cancel(true);
            throw new PaymentGatewayException(orderId);
        } catch (ExecutionException e) {
            throw new PaymentGatewayException(orderId);
        } catch (InterruptedException e) {
            call.cancel(true);
            Thread.currentThread().interrupt();
            throw new PaymentGatewayException(orderId);
        }
    }

    // Runs when the call fails or the circuit is open. We never invent a success, so the caller gets 503
    private String paymentFallback(Long orderId, BigDecimal amount, Throwable cause){
        log.warn("Payment gateway call failed for order {}: {}", orderId, cause.toString());
        throw new PaymentGatewayException(orderId);
    }

    // The pretend remote call
    private String callGateway(Long orderId) throws InterruptedException {
        log.info("Calling payment gateway for order {}", orderId);
        Thread.sleep(delay);
        if(fail || callCount.incrementAndGet() <= failFirstCalls){
            throw new PaymentGatewayException(orderId);
        }
        return transactions.computeIfAbsent(orderId, id -> "PAY-" + UUID.randomUUID());
    }
}
