package com.ekjot.orderprocessing.config;

import org.apache.kafka.clients.admin.NewTopic;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.kafka.config.TopicBuilder;

@Configuration
public class KafkaTopicConfig {

    public static final String ORDER_EVENTS_TOPIC = "order-events";
    public static final String ORDER_EVENTS_DLT = "order-events.DLT";

    @Bean
    public NewTopic orderEventTopic(){
        return TopicBuilder.name(ORDER_EVENTS_TOPIC).partitions(1).replicas(1).build();
    }

    @Bean
    public NewTopic orderEventDltTopic(){
        return TopicBuilder.name(ORDER_EVENTS_DLT).partitions(1).replicas(1).build();
    }
}
