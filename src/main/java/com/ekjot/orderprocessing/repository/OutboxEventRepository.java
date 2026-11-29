package com.ekjot.orderprocessing.repository;

import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.enums.OutboxStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface OutboxEventRepository extends JpaRepository<OutboxEvent, Long> {
    // For the publisher: oldest first, in batches, so a large backlog is not loaded at once.
    // id breaks the tie when two events share the same createdAt.
    List<OutboxEvent> findTop50ByStatusOrderByCreatedAtAscIdAsc(OutboxStatus status);
}
