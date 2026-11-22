package com.ekjot.orderprocessing.service.notification;

import com.ekjot.orderprocessing.entity.Notification;
import com.ekjot.orderprocessing.enums.NotificationChannel;

public interface NotificationSender {

    NotificationChannel channel();

    void send(Notification notification);
}
