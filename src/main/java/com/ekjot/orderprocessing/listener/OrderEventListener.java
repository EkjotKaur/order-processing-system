package com.ekjot.orderprocessing.listener;

import com.ekjot.orderprocessing.config.KafkaTopicConfig;
import com.ekjot.orderprocessing.event.OrderEventMessage;
import com.ekjot.orderprocessing.exception.InvalidEventException;
import com.ekjot.orderprocessing.service.NotificationService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OrderEventListener {
    private final NotificationService notificationService;
    private final JsonMapper jsonMapper;
    private static final Logger log = LoggerFactory.getLogger(OrderEventListener.class);

    public OrderEventListener(NotificationService notificationService,JsonMapper jsonMapper){
        this.notificationService = notificationService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = KafkaTopicConfig.ORDER_EVENTS_TOPIC)
    public void consumeEvent(String json){
        OrderEventMessage event = jsonMapper.readValue(json, OrderEventMessage.class);
        // Valid JSON can still lack fields (they become null); reject it here with a clear reason
        if (event.eventId() == null || event.customerId() == null
                || event.orderId() == null || event.type() == null) {
            throw new InvalidEventException(json);
        }
        if(notificationService.doesEventExists(event.eventId())){
            log.info("event already sent with eventId={}", event.eventId());
            return;
        }
        String message = notificationService.buildMessage(event);
        notificationService.notify(event.eventId(), event.customerId(), event.orderId(), event.type(), message);
    }
}
