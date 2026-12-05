package com.ekjot.orderprocessing.service;

import com.ekjot.orderprocessing.entity.Customer;
import com.ekjot.orderprocessing.entity.Notification;
import com.ekjot.orderprocessing.enums.NotificationChannel;
import com.ekjot.orderprocessing.enums.NotificationStatus;
import com.ekjot.orderprocessing.enums.NotificationType;
import com.ekjot.orderprocessing.event.OrderEventMessage;
import com.ekjot.orderprocessing.exception.NotificationSendException;
import com.ekjot.orderprocessing.repository.NotificationRepository;
import com.ekjot.orderprocessing.service.notification.NotificationSender;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class NotificationService {
    private final NotificationRepository notificationRepository;
    private final CustomerService customerService;
    private final Map<NotificationChannel, NotificationSender> senders;

    private static final int MAX_RETRIES = 3;

    private static final Logger log = LoggerFactory.getLogger(NotificationService.class);

    public NotificationService(NotificationRepository notificationRepository, CustomerService customerService, List<NotificationSender> senders){
        this.notificationRepository = notificationRepository;
        this.customerService = customerService;
        this.senders = senders.stream().collect(Collectors.toMap(NotificationSender::channel, Function.identity()));
    }

    @Transactional
    public void notify(Long eventId, Long customerId, Long orderId, NotificationType type, String message){
        Customer customer = customerService.getCustomerById(customerId);

        Map<NotificationChannel, String> recipients = buildRecipients(customer);

        for(Map.Entry<NotificationChannel, String> entry: recipients.entrySet()) {
            deliver(eventId, customerId, orderId, type, message, entry.getKey(), entry.getValue());
        }

    }

    private Map<NotificationChannel, String> buildRecipients(Customer customer){
        Map<NotificationChannel, String> recipients = new EnumMap<>(NotificationChannel.class);

        for(Map.Entry<NotificationChannel, NotificationSender> entry: senders.entrySet()){
            String recipient = switch(entry.getKey()){
                case NotificationChannel.EMAIL -> customer.getEmail();
                case NotificationChannel.SMS -> customer.getPhone();
                case NotificationChannel.PUSH -> customer.getDeviceToken();
            };
            if(recipient!=null && !recipient.isBlank()){
                recipients.put(entry.getKey(), recipient);
            }
        }
        return recipients;
    }

    private void deliver(Long eventId, Long customerId, Long orderId, NotificationType type, String message, NotificationChannel channel, String recipient){
        Notification notification = new Notification();
        notification.setEventId(eventId);
        notification.setCustomerId(customerId);
        notification.setOrderId(orderId);
        notification.setType(type);
        notification.setMessage(message);
        notification.setChannel(channel);
        notification.setRecipient(recipient);

        notification.setCreatedAt(LocalDateTime.now());
        notification.setStatus(NotificationStatus.PENDING);

        notificationRepository.save(notification);

        send(notification);
    }

    @Transactional
    public void retryFailed(){
        List<Notification> notifications = notificationRepository.findByStatusAndRetryCountLessThan(NotificationStatus.FAILED, MAX_RETRIES);

        for(Notification notification: notifications){
            // Counted before sending, so a failed attempt still uses up a retry
            notification.setRetryCount(notification.getRetryCount() + 1);
            send(notification);
        }
    }

    // Callers are transactional, so these changes are saved at commit (dirty checking)
    private void send(Notification notification){
        try{
            senders.get(notification.getChannel()).send(notification);
            notification.setStatus(NotificationStatus.SENT);
            notification.setSentAt(LocalDateTime.now());
            notification.setLastError(null);
            log.info("Notification sent: id={} channel={} orderId={}", notification.getId(), notification.getChannel(), notification.getOrderId());
        } catch (NotificationSendException e){
            notification.setStatus(NotificationStatus.FAILED);
            notification.setLastError(e.getMessage());
            log.warn("Notification failed: id={} channel={} error={}", notification.getId(), notification.getChannel(), e.getMessage());
        }
        notification.setUpdatedAt(LocalDateTime.now());
    }

    public String buildMessage(OrderEventMessage event){
        Long orderId = event.orderId();
        return switch (event.type()){
            case ORDER_CREATED -> "Your order #" + orderId + " has been placed.";
            case ORDER_CONFIRMED -> "Your order #" + orderId + " is confirmed.";
            case ORDER_CANCELLED -> "Your order #" + orderId + " has been cancelled.";
            case PAYMENT_SUCCESS -> "Payment received for order #" + orderId + ".";
            case PAYMENT_FAILED -> "Payment failed for order #" + orderId + ". Please try again.";
            case PAYMENT_REFUNDED -> "Your payment for order #" + orderId + " has been refunded.";
            case SHIPMENT_SHIPPED -> "Your order #" + orderId + " has been shipped.";
            case SHIPMENT_DELIVERED -> "Your order #" + orderId + " has been delivered.";
            case SHIPMENT_RETURNED -> "Your order #" + orderId + " has been returned.";
        };
    }

    public boolean doesEventExists(Long eventId){
        return notificationRepository.existsByEventId(eventId);
    }
}
