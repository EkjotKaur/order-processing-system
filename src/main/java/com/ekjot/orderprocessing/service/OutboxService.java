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

    // Temporary failure (Kafka unreachable): the event stays PENDING and is retried until it succeeds.
    // retryCount and lastError are kept for monitoring.
    @Transactional
    public void recordFailure(Long eventId, String error){
        saveFailure(eventId, error, false);
    }

    // Permanent failure (Kafka rejected the message, e.g. too large): retrying cannot help, so the event
    // is marked FAILED and set aside, letting the events behind it be published.
    @Transactional
    public void recordPermanentFailure(Long eventId, String error){
        saveFailure(eventId, error, true);
    }

    private void saveFailure(Long eventId, String error, boolean permanent){
        Optional<OutboxEvent> outboxEvent = outboxEventRepository.findById(eventId);
        if(outboxEvent.isPresent()){
            OutboxEvent event = outboxEvent.get();
            // A failed duplicate attempt must not overwrite an event that already succeeded
            if(event.getStatus() != OutboxStatus.PENDING){
                return;
            }
            event.setRetryCount(event.getRetryCount() + 1);
            if(permanent){
                event.setStatus(OutboxStatus.FAILED);
            }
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
