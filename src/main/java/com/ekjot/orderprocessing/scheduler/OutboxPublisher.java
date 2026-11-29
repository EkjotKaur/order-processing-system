package com.ekjot.orderprocessing.scheduler;

import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.service.OutboxService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class OutboxPublisher {

    private final OutboxService outboxService;
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);

    public OutboxPublisher(OutboxService outboxService){
        this.outboxService = outboxService;
    }

    @Scheduled(fixedDelay = 5000)
    public void publishPendingEvent(){
        for(OutboxEvent event: outboxService.findPending()){
            try{
                outboxService.process(event.getId());
            } catch (RuntimeException e){
                log.warn("Could not process outbox event id={}", event.getId(), e);
                outboxService.recordFailure(event.getId(), e.getMessage());
            }
        }
    }
}
