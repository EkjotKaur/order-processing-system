package com.ekjot.orderprocessing.exception;

public class PaymentGatewayException extends RuntimeException {
    public PaymentGatewayException(Long orderId) {
        super("Payment gateway is unavailable for orderId: " + orderId + ", please retry.");
    }
}
