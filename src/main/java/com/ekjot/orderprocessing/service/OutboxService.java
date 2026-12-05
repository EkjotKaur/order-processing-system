package com.ekjot.orderprocessing.service;

import com.ekjot.orderprocessing.entity.OutboxEvent;
import com.ekjot.orderprocessing.enums.OutboxStatus;
import com.ekjot.orderprocessing.repository.OutboxEventRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Service
public class OutboxService {
    private final OutboxEventRepository outboxEventRepository;

    public OutboxService(OutboxEventRepository outboxEventRepository){
        this.outboxEventRepository = outboxEventRepository;
    }

    public List<OutboxEvent> findPending(){
        return outboxEventRepository.findTop50ByStatusOrderByCreatedAtAscIdAsc(OutboxStatus.PENDING);
    }

    @Transactional
    public void recordFailure(Long eventId, String error){
        Optional<OutboxEvent> outboxEvent = outboxEventRepository.findById(eventId);
        if(outboxEvent.isPresent()){
            OutboxEvent event = outboxEvent.get();
            // A failed duplicate attempt must not overwrite an event that already succeeded
            if(event.getStatus() != OutboxStatus.PENDING){
                return;
            }
            // Publishing only fails when Kafka is unreachable, which is temporary, so the event stays PENDING
            // and is retried until it succeeds. retryCount and lastError are kept for monitoring.
            // (Permanent errors happen in the consumer and go to the dead-letter topic.)
            event.setRetryCount(event.getRetryCount() + 1);
            if (error != null && error.length() > 500) {
                error = error.substring(0, 500);
            }
            event.setLastError(error);
            outboxEventRepository.save(event);
        }
    }

    @Transactional
    public void recordSuccess(Long eventId){
        Optional<OutboxEvent> outboxEvent = outboxEventRepository.findById(eventId);
        if(outboxEvent.isPresent()){
            OutboxEvent event = outboxEvent.get();

            if(event.getStatus() != OutboxStatus.PENDING){
                return;
            }
            event.setStatus(OutboxStatus.PROCESSED);
            event.setProcessedAt(LocalDateTime.now());
            outboxEventRepository.save(event);
        }
    }


}
