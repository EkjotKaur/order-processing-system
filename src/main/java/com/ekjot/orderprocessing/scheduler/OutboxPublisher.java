package com.ekjot.orderprocessing.scheduler;

import com.ekjot.orderprocessing.config.KafkaTopicConfig;
import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.event.OrderEventMessage;
import com.ekjot.orderprocessing.service.OutboxService;
import org.apache.kafka.common.errors.RetriableException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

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
            } catch (InterruptedException e){
                // The app is shutting down: keep the interrupt signal and stop, without counting a failure
                Thread.currentThread().interrupt();
                return;
            } catch (Exception e){
                if(isTemporary(e)){
                    log.warn("Could not publish outbox event id={}, will retry", event.getId(), e);
                    outboxService.recordFailure(event.getId(), rootCause(e));
                    // Kafka is most likely down, so the remaining events would fail too (each waiting up to 60s).
                    // Stopping here also keeps events in order: a later event is never sent before an earlier one.
                    break;
                }
                // Kafka rejected this message and always will: set it aside and carry on with the next event
                log.error("Outbox event id={} can never be published, marking it FAILED", event.getId(), e);
                outboxService.recordPermanentFailure(event.getId(), rootCause(e));
            }
        }
    }

    // Kafka's temporary errors (broker down, timeouts) all extend RetriableException. The real error is
    // wrapped by Spring and by the future, so look through the whole cause chain.
    private boolean isTemporary(Throwable e){
        while(e != null){
            if(e instanceof RetriableException || e instanceof TimeoutException){
                return true;
            }
            e = e.getCause();
        }
        return false;
    }

    // The outer exceptions only say "Send failed"; the innermost one says why (e.g. RecordTooLargeException: ...)
    private String rootCause(Throwable e){
        while(e.getCause() != null && e.getCause() != e){
            e = e.getCause();
        }
        return e.getClass().getSimpleName() + ": " + e.getMessage();
    }
}
