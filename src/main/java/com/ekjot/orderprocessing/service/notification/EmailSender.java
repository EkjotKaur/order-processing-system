package com.ekjot.orderprocessing.service.notification;

import com.ekjot.orderprocessing.entity.Notification;
import com.ekjot.orderprocessing.enums.NotificationChannel;
import com.ekjot.orderprocessing.exception.NotificationSendException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

@Component
public class EmailSender implements NotificationSender {

    private static final Logger log = LoggerFactory.getLogger(EmailSender.class);

    @Override
    public NotificationChannel channel(){
        return NotificationChannel.EMAIL;
    }

    @Override
    public void send(Notification notification){
        if(notification.getRecipient().contains("fail")){
            throw new NotificationSendException(channel(), notification.getRecipient());
        }
        log.info("[EMAIL] to={} type={}", notification.getRecipient(), notification.getType());
    }
}
