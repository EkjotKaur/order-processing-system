package com.ekjot.orderprocessing.listener;

import com.ekjot.orderprocessing.config.KafkaTopicConfig;
import com.ekjot.orderprocessing.event.OrderEventMessage;
import com.ekjot.orderprocessing.service.NotificationService;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;
import tools.jackson.databind.json.JsonMapper;

@Component
public class OrderEventListener {
    private final NotificationService notificationService;
    private final JsonMapper jsonMapper;

    public OrderEventListener(NotificationService notificationService,JsonMapper jsonMapper){
        this.notificationService = notificationService;
        this.jsonMapper = jsonMapper;
    }

    @KafkaListener(topics = KafkaTopicConfig.ORDER_EVENTS_TOPIC)
    public void consumeEvent(String json){
        OrderEventMessage event = jsonMapper.readValue(json, OrderEventMessage.class);
        String message = notificationService.buildMessage(event);
        notificationService.notify(event.eventId(), event.customerId(), event.orderId(), event.type(), message);
    }
}
