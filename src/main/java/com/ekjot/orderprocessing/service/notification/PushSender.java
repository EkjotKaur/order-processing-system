package com.ekjot.orderprocessing.service.notification;

import com.ekjot.orderprocessing.entity.Notification;
import com.ekjot.orderprocessing.enums.NotificationChannel;
import com.ekjot.orderprocessing.exception.NotificationSendException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class PushSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(PushSender.class);

    @Override
    public NotificationChannel channel(){
        return NotificationChannel.PUSH;
    }

    @Override
    public void send(Notification notification){
        if(notification.getRecipient().contains("fail")){
            throw new NotificationSendException(channel(), notification.getRecipient());
        }
        log.info("[PUSH] to={} type={}", notification.getRecipient(), notification.getType());
    }
}
