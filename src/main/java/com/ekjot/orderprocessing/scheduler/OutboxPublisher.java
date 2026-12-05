package com.ekjot.orderprocessing.scheduler;

import com.ekjot.orderprocessing.config.KafkaTopicConfig;
import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.event.OrderEventMessage;
import com.ekjot.orderprocessing.service.OutboxService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.concurrent.TimeUnit;

@Component
public class OutboxPublisher {

    private final OutboxService outboxService;
    private final KafkaTemplate<String, String> template;
    private final JsonMapper jsonMapper;
    private static final Logger log = LoggerFactory.getLogger(OutboxPublisher.class);


    public OutboxPublisher(OutboxService outboxService, KafkaTemplate<String, String> template, JsonMapper jsonMapper){
        this.outboxService = outboxService;
        this.template = template;
        this.jsonMapper = jsonMapper;
    }

    @Scheduled(fixedDelay = 5000)
    public void publishPendingEvent(){
        for(OutboxEvent event: outboxService.findPending()){
            try{
                OrderEventMessage message = new OrderEventMessage(event.getId(), event.getCustomerId(), event.getOrderId(), event.getType());
                String json = jsonMapper.writeValueAsString(message);
                template.send(KafkaTopicConfig.ORDER_EVENTS_TOPIC, String.valueOf(event.getOrderId()), json).get(15, TimeUnit.SECONDS);
                outboxService.recordSuccess(event.getId());
            } catch (Exception e){
                log.warn("Could not process outbox event id={}", event.getId(), e);
                outboxService.recordFailure(event.getId(), e.getMessage());
                // Kafka is most likely down, so the remaining events would fail too (each waiting up to 60s).
                // Stopping here also keeps events in order: a later event is never sent before an earlier one.
                break;
            }
        }
    }
}
