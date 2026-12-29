package com.ekjot.orderprocessing.gateway;

import com.ekjot.orderprocessing.exception.PaymentGatewayException;
import io.github.resilience4j.circuitbreaker.annotation.CircuitBreaker;
import io.github.resilience4j.retry.annotation.Retry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

// OUR side of the call: waits at most `timeout`, retries, and stops calling when the gateway keeps failing.
// To use a real payment company, replace FakePaymentGateway; this class stays as it is.
@Component
public class PaymentGatewayClient {

    private static final Logger log = LoggerFactory.getLogger(PaymentGatewayClient.class);

    private final FakePaymentGateway gateway;
    private final Duration timeout;
    // Each gateway call runs on its own thread, so the request thread can stop waiting for it
    private final ExecutorService executor = Executors.newVirtualThreadPerTaskExecutor();

    public PaymentGatewayClient(FakePaymentGateway gateway,
                                @Value("${payment-gateway.timeout:2s}") Duration timeout){
        this.gateway = gateway;
        this.timeout = timeout;
    }

    // Retry is the outer layer: it tries up to max-attempts times, each try passing through the circuit breaker.
    // The fallback sits here, so it only runs once all tries are used up (or the circuit is open).
    @Retry(name = "paymentGateway", fallbackMethod = "paymentFallback")
    @CircuitBreaker(name = "paymentGateway")
    public String startPayment(Long orderId, BigDecimal amount){
        Map<String, String> context = MDC.getCopyOfContextMap();
        Future<String> call = executor.submit(() -> {
            if(context!=null){
                MDC.setContextMap(context);
            }
            try{
                return gateway.callGateway(orderId);
            } finally {
                MDC.clear();
            }
        });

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
}
