package com.ekjot.orderprocessing.repository;

import com.ekjot.orderprocessing.entity.Notification;
import com.ekjot.orderprocessing.enums.NotificationStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface NotificationRepository extends JpaRepository<Notification, Long> {
    // For the retry job: failed notifications that still have retries left
    List<Notification> findByStatusAndRetryCountLessThan(NotificationStatus status, int maxRetries);

    List<Notification> findByOrderId(Long orderId);

    boolean existsByEventId(Long eventId);
}
