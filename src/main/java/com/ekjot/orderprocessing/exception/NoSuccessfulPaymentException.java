package com.ekjot.orderprocessing.exception;

public class NoSuccessfulPaymentException extends RuntimeException {
    public NoSuccessfulPaymentException(Long orderId) {
        super("No successful payment to refund for order " + orderId);
    }
}
