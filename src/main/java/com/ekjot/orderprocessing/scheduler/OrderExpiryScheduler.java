package com.ekjot.orderprocessing.scheduler;

import com.ekjot.orderprocessing.entity.Order;
import com.ekjot.orderprocessing.service.OrderService;
import com.ekjot.orderprocessing.service.saga.OrderSaga;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.List;

@Component
public class OrderExpiryScheduler {
    private final OrderService orderService;
    private final OrderSaga orderSaga;
    private static final long PAYMENT_TIMEOUT_MINUTES = 15;
    private static final Logger log =  LoggerFactory.getLogger(OrderExpiryScheduler.class);

    public OrderExpiryScheduler(OrderService orderService, OrderSaga orderSaga){
        this.orderService = orderService;
        this.orderSaga = orderSaga;
    }

    @Scheduled(fixedDelay = 60000)
    public void cancelUnpaidOrders(){
        List<Order> orders = orderService.getStaleOrders(LocalDateTime.now().minusMinutes(PAYMENT_TIMEOUT_MINUTES));
        for(Order order: orders){
            try {
                orderSaga.cancelOrder(order.getId());
            } catch (Exception e){
                log.warn("Couldn't handle cancel order for orderId={} and error={}", order.getId(), e.getMessage());
            }
        }

    }
}
