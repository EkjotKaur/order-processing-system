package com.ekjot.orderprocessing.listener;

import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.enums.OutboxStatus;
import com.ekjot.orderprocessing.event.OrderEvent;
import com.ekjot.orderprocessing.repository.OutboxEventRepository;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;

@Component
public class OutboxEventListener {

    private final OutboxEventRepository outboxEventRepository;

    public OutboxEventListener(OutboxEventRepository outboxEventRepository){
        this.outboxEventRepository = outboxEventRepository;
    }

    @EventListener
    @Transactional(propagation = Propagation.MANDATORY)
    public void saveToOutbox(OrderEvent event){
        OutboxEvent outboxEvent = new OutboxEvent();
        outboxEvent.setCustomerId(event.customerId());
        outboxEvent.setOrderId(event.orderId());
        outboxEvent.setType(event.type());
        outboxEvent.setStatus(OutboxStatus.PENDING);
        outboxEvent.setCreatedAt(LocalDateTime.now());

        outboxEventRepository.save(outboxEvent);
    }
}
