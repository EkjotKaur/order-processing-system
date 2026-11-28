package com.ekjot.orderprocessing.event;

import com.ekjot.orderprocessing.enums.NotificationType;

public record OrderEvent(Long customerId, Long orderId, NotificationType type) {
}
