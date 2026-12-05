package com.ekjot.orderprocessing.service;

import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.enums.OutboxStatus;
import com.ekjot.orderprocessing.event.OrderEvent;
import com.ekjot.orderprocessing.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class OutboxService {
    private final OutboxEventRepository outboxEventRepository;
    private final NotificationService notificationService;

    private static final int MAX_RETRIES = 3;

    public OutboxService(OutboxEventRepository outboxEventRepository, NotificationService notificationService){
        this.outboxEventRepository = outboxEventRepository;
        this.notificationService = notificationService;
    }

    public List<OutboxEvent> findPending(){
        return outboxEventRepository.findTop50ByStatusOrderByCreatedAtAscIdAsc(OutboxStatus.PENDING);
    }

    @Transactional
    public void process(Long eventId){
        Optional<OutboxEvent> outboxEvent = outboxEventRepository.findById(eventId);
        if(outboxEvent.isPresent()){
            OutboxEvent event = outboxEvent.get();
            // Someone else may have handled it since findPending() returned it
            if(event.getStatus() != OutboxStatus.PENDING){
                return;
            }
            OrderEvent orderEvent = new OrderEvent(event.getCustomerId(), event.getOrderId(), event.getType());
            String message = buildMessage(orderEvent);
            notificationService.notify(event.getId(), orderEvent.customerId(), orderEvent.orderId(), orderEvent.type(), message);
            event.setStatus(OutboxStatus.PROCESSED);
            event.setProcessedAt(LocalDateTime.now());
            outboxEventRepository.save(event);
        }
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

    @Transactional
    public void recordFailure(Long eventId, String error){
        Optional<OutboxEvent> outboxEvent = outboxEventRepository.findById(eventId);
        if(outboxEvent.isPresent()){
            OutboxEvent event = outboxEvent.get();
            // A failed duplicate attempt must not overwrite an event that already succeeded
            if(event.getStatus() != OutboxStatus.PENDING){
                return;
            }
            event.setRetryCount(event.getRetryCount() + 1);
            if(event.getRetryCount() >= MAX_RETRIES){
                event.setStatus(OutboxStatus.FAILED);
            }
            if (error != null && error.length() > 500) {
                error = error.substring(0, 500);
            }
            event.setLastError(error);
            outboxEventRepository.save(event);
        }
    }

    @Transactional
    public void recordSuccess(Long eventId){
        Optional<OutboxEvent> outboxEvent = outboxEventRepository.findById(eventId);
        if(outboxEvent.isPresent()){
            OutboxEvent event = outboxEvent.get();

            if(event.getStatus() != OutboxStatus.PENDING){
                return;
            }
            event.setStatus(OutboxStatus.PROCESSED);
            event.setProcessedAt(LocalDateTime.now());
            outboxEventRepository.save(event);
        }
    }


}
