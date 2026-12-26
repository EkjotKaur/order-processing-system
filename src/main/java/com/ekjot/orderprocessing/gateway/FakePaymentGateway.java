package com.ekjot.orderprocessing.gateway;

import com.ekjot.orderprocessing.exception.PaymentGatewayException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;

// Stands in for an outside payment company, so we can make it slow or broken on purpose
@Component
public class FakePaymentGateway {

    private static final Logger log = LoggerFactory.getLogger(FakePaymentGateway.class);

    private final Duration delay;
    private final boolean fail;
    private final Duration timeout;
    // Each gateway call runs on its own thread, so the request thread can stop waiting for it
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public FakePaymentGateway(@Value("${payment-gateway.delay:0ms}") Duration delay,
                              @Value("${payment-gateway.fail:false}") boolean fail,
                              @Value("${payment-gateway.timeout:2s}") Duration timeout){
        this.delay = delay;
        this.fail = fail;
        this.timeout = timeout;
    }

    @CircuitBreaker(name = "paymentGateway", fallbackMethod = "paymentFallback")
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
        Thread.sleep(delay);
        if(fail){
            throw new PaymentGatewayException(orderId);
        }
        return "PAY-" + UUID.randomUUID();
    }
}
