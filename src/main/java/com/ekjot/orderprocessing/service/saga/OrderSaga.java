package com.ekjot.orderprocessing.service.saga;

import com.ekjot.orderprocessing.dto.response.OrderResponse;
import com.ekjot.orderprocessing.dto.response.PaymentResponse;
import com.ekjot.orderprocessing.entity.Order;
import com.ekjot.orderprocessing.entity.OrderItem;
import com.ekjot.orderprocessing.enums.OrderStatus;
import com.ekjot.orderprocessing.service.InventoryService;
import com.ekjot.orderprocessing.service.OrderService;
import com.ekjot.orderprocessing.service.PaymentService;
import com.ekjot.orderprocessing.service.ShipmentService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderSaga {
    private final OrderService orderService;
    private final PaymentService paymentService;
    private final InventoryService inventoryService;
    private final ShipmentService shipmentService;


    public OrderSaga(OrderService orderService, PaymentService paymentService, InventoryService inventoryService, ShipmentService shipmentService){
        this.orderService = orderService;
        this.paymentService = paymentService;
        this.inventoryService = inventoryService;
        this.shipmentService = shipmentService;
    }

    @Transactional
    public PaymentResponse confirmPayment(Long paymentId){
        PaymentResponse paymentResponse =  paymentService.confirmPayment(paymentId);
        Order order = orderService.getOrderById(paymentResponse.getOrderId());
        if(order.getStatus() == OrderStatus.CREATED){
            orderService.confirmOrder(order.getId());
        } else if(order.getStatus() == OrderStatus.CANCELLED){
            return paymentService.refundPayment(order.getId());
        }
        return paymentResponse;
    }

    @Transactional
    public OrderResponse cancelOrder(Long orderId){
        Order order = orderService.getOrderById(orderId);
        OrderStatus status = order.getStatus();

        OrderResponse orderResponse = orderService.cancelOrder(orderId);
        for(OrderItem orderItem: order.getOrderItems()) {
            Long productId = orderItem.getProductId();
            if(status == OrderStatus.CREATED){
                inventoryService.releaseReservation(productId, orderItem.getQuantity());
            } else {
                inventoryService.returnStock(productId, orderItem.getQuantity());
            }

        }

        if(status == OrderStatus.CONFIRMED){
            paymentService.refundPayment(orderId);
            // A shipment may exist but not have left the warehouse yet; stop it so it cannot be shipped
            shipmentService.cancelShipment(orderId);
        }

        return orderResponse;

    }
}
