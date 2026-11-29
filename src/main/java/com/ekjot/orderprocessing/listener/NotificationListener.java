package com.ekjot.orderprocessing.listener;

import com.ekjot.orderprocessing.event.OrderEvent;
import com.ekjot.orderprocessing.service.NotificationService;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

@Component
public class NotificationListener {
    private final NotificationService notificationService;

    public NotificationListener(NotificationService notificationService){
        this.notificationService = notificationService;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void onOrderEvent(OrderEvent event){
        String message = buildMessage(event);
        notificationService.notify(event.customerId(), event.orderId(), event.type(), message);
    }

    private String buildMessage(OrderEvent event){
        Long orderId = event.orderId();
        return switch (event.type()){
            case ORDER_CREATED -> "Your order #" + orderId + " has been placed.";
            case ORDER_CONFIRMED -> "Your order #" + orderId + " is confirmed.";
            case ORDER_CANCELLED -> "Your order #" + orderId + " has been cancelled.";
            case PAYMENT_SUCCESS -> "Payment received for order #" + orderId + ".";
            case PAYMENT_FAILED -> "Payment failed for order #" + orderId + ". Please try again.";
            case SHIPMENT_SHIPPED -> "Your order #" + orderId + " has been shipped.";
            case SHIPMENT_DELIVERED -> "Your order #" + orderId + " has been delivered.";
            case SHIPMENT_RETURNED -> "Your order #" + orderId + " has been returned.";
        };
    }

}
