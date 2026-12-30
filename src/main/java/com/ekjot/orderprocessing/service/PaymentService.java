package com.ekjot.orderprocessing.service;

import com.ekjot.orderprocessing.dto.request.CreatePaymentRequest;
import com.ekjot.orderprocessing.dto.response.PaymentResponse;
import com.ekjot.orderprocessing.entity.Order;
import com.ekjot.orderprocessing.entity.Payment;
import com.ekjot.orderprocessing.enums.NotificationType;
import com.ekjot.orderprocessing.enums.OrderStatus;
import com.ekjot.orderprocessing.enums.PaymentStatus;
import com.ekjot.orderprocessing.event.OrderEvent;
import com.ekjot.orderprocessing.exception.InvalidOrderStateException;
import com.ekjot.orderprocessing.exception.InvalidPaymentStateException;
import com.ekjot.orderprocessing.exception.NoSuccessfulPaymentException;
import com.ekjot.orderprocessing.exception.PaymentAlreadyExistsException;
import com.ekjot.orderprocessing.exception.PaymentGatewayException;
import com.ekjot.orderprocessing.exception.PaymentNotFoundException;
import com.ekjot.orderprocessing.gateway.PaymentGatewayClient;
import com.ekjot.orderprocessing.repository.PaymentRepository;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@Service
public class PaymentService {

    private final PaymentRepository paymentRepository;
    private final OrderService orderService;
    private final ApplicationEventPublisher eventPublisher;
    private final PaymentGatewayClient paymentGateway;

    private final MeterRegistry meterRegistry;


    public PaymentService(PaymentRepository paymentRepository, OrderService orderService, ApplicationEventPublisher eventPublisher, PaymentGatewayClient paymentGateway, MeterRegistry meterRegistry){
        this.paymentRepository = paymentRepository;
        this.orderService = orderService;
        this.eventPublisher = eventPublisher;
        this.paymentGateway = paymentGateway;
        this.meterRegistry = meterRegistry;
    }


    private void publishPaymentEvent(Long orderId, NotificationType type){
        Long customerId = orderService.getOrderById(orderId).getCustomerId();
        eventPublisher.publishEvent(new OrderEvent(customerId, orderId, type));
    }

    private PaymentResponse mapToPaymentResponse(Payment payment){
        return new PaymentResponse(payment.getId(), payment.getOrderId(), payment.getAmount(), payment.getPaymentMethod(), payment.getStatus(), payment.getPaymentGatewayTransactionId(), payment.getCreatedAt());
    }

    private Payment getPaymentById(Long paymentId){
        return paymentRepository.findById(paymentId).orElseThrow(() -> new PaymentNotFoundException(paymentId));
    }

    private boolean havePendingPayment(Long orderId){
        return paymentRepository.findByOrderIdAndStatus(orderId, PaymentStatus.PENDING).isPresent();
    }

    private boolean haveSuccessfulPayment(Long orderId){
        return paymentRepository.findByOrderIdAndStatus(orderId, PaymentStatus.SUCCESS).isPresent();
    }

    private void countPayment(String result){
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                meterRegistry.counter("payments", "result", result).increment();
            }
        });
    }

    // Not @Transactional on purpose: the PENDING payment is saved (and committed) first, then the gateway is called with
    // no transaction open. So a charge always has a record, and no database connection is held while we wait for the gateway.
    public PaymentResponse createPayment(CreatePaymentRequest request){
        Long orderId = request.getOrderId();
        Order order = orderService.getOrderById(orderId);
        boolean paymentExists = haveSuccessfulPayment(orderId) || havePendingPayment(orderId);
        if(order.getStatus() != OrderStatus.CREATED){
            throw new InvalidOrderStateException(orderId, order.getStatus());
        }
        if(paymentExists){
            throw new PaymentAlreadyExistsException(orderId);
        }
        Payment payment = new Payment();
        payment.setOrderId(orderId);
        payment.setAmount(order.getTotalAmount());
        payment.setStatus(PaymentStatus.PENDING);
        payment.setPaymentMethod(request.getPaymentMethod());
        LocalDateTime now = LocalDateTime.now();
        payment.setCreatedAt(now);
        payment.setUpdatedAt(now);

        paymentRepository.save(payment);

        try {
            // The gateway gives the transaction id when the payment starts
            payment.setPaymentGatewayTransactionId(paymentGateway.startPayment(orderId, payment.getAmount()));
        } catch (PaymentGatewayException e) {
            // Mark it FAILED so the customer can try again (a PENDING payment would block a new one)
            payment.setStatus(PaymentStatus.FAILED);
            payment.setUpdatedAt(LocalDateTime.now());
            paymentRepository.save(payment);
            // No transaction here (the save above is already committed), so count right away
            meterRegistry.counter("payments", "result", "failed").increment();
            throw e;
        }
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepository.save(payment);

        return mapToPaymentResponse(payment);
    }

    public PaymentResponse getPayment(Long paymentId){
        Payment payment = getPaymentById(paymentId);
        return mapToPaymentResponse(payment);
    }

    @Transactional
    public PaymentResponse confirmPayment(Long paymentId){
        Payment payment = getPaymentById(paymentId);
        Long orderId = payment.getOrderId();

        if(payment.getStatus() != PaymentStatus.PENDING){
            throw new InvalidPaymentStateException(paymentId, payment.getStatus());
        }

        payment.setStatus(PaymentStatus.SUCCESS);
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepository.save(payment);
        countPayment("success");
        // Published first, so the customer hears "payment received" before "order confirmed"
        publishPaymentEvent(orderId, NotificationType.PAYMENT_SUCCESS);
        return mapToPaymentResponse(payment);
    }

    @Transactional
    public PaymentResponse failPayment(Long paymentId){
        Payment payment = getPaymentById(paymentId);
        if(payment.getStatus() != PaymentStatus.PENDING){
            throw new InvalidPaymentStateException(paymentId, payment.getStatus());
        }
        payment.setStatus(PaymentStatus.FAILED);
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepository.save(payment);
        countPayment("failed");
        publishPaymentEvent(payment.getOrderId(), NotificationType.PAYMENT_FAILED);
        return mapToPaymentResponse(payment);
    }

    @Transactional
    public PaymentResponse refundPayment(Long orderId){
        Payment payment = paymentRepository.findByOrderIdAndStatus(orderId, PaymentStatus.SUCCESS).orElseThrow(() -> new NoSuccessfulPaymentException(orderId));
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setUpdatedAt(LocalDateTime.now());
        paymentRepository.save(payment);
        countPayment("refunded");
        publishPaymentEvent(payment.getOrderId(), NotificationType.PAYMENT_REFUNDED);
        return mapToPaymentResponse(payment);

    }
}
