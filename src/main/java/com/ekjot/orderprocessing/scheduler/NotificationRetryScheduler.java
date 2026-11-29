package com.ekjot.orderprocessing.scheduler;

import com.ekjot.orderprocessing.service.NotificationService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class NotificationRetryScheduler {
    private final NotificationService notificationService;

    public NotificationRetryScheduler(NotificationService notificationService){
        this.notificationService = notificationService;
    }

    @Scheduled(fixedDelay = 30000)
    public void retryFailedNotification(){
        notificationService.retryFailed();
    }
}
