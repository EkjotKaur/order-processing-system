package com.ekjot.orderprocessing.gateway;

import com.ekjot.orderprocessing.exception.PaymentGatewayException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.Duration;
import java.util.UUID;

// Stands in for an outside payment company, so we can make it slow or broken on purpose
@Component
public class FakePaymentGateway {

    private final Duration delay;
    private final boolean fail;

    public FakePaymentGateway(@Value("${payment-gateway.delay:0ms}") Duration delay,
                              @Value("${payment-gateway.fail:false}") boolean fail){
        this.delay = delay;
        this.fail = fail;
    }

    public String startPayment(Long orderId, BigDecimal amount){
        try {
            Thread.sleep(delay);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new PaymentGatewayException(orderId);
        }
        if(fail){
            throw new PaymentGatewayException(orderId);
        }
        return "PAY-" + UUID.randomUUID();
    }
}
