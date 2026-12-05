package com.ekjot.orderprocessing.event;

import com.ekjot.orderprocessing.enums.NotificationType;

public record OrderEventMessage(Long eventId, Long customerId, Long orderId, NotificationType type) {
}
