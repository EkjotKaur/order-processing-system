package com.ekjot.orderprocessing.exception;

import com.ekjot.orderprocessing.enums.NotificationChannel;

public class NotificationSendException extends RuntimeException {
    public NotificationSendException(NotificationChannel channel, String recipient) {
        super("Failed to deliver " + channel + " notification to " + recipient);
    }
}
