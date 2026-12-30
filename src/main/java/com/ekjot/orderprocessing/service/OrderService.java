package com.ekjot.orderprocessing.service;

import com.ekjot.orderprocessing.dto.request.CreateOrderItemRequest;
import com.ekjot.orderprocessing.dto.request.CreateOrderRequest;
import com.ekjot.orderprocessing.dto.request.ShippingAddressRequest;
import com.ekjot.orderprocessing.dto.response.OrderItemResponse;
import com.ekjot.orderprocessing.dto.response.OrderResponse;
import com.ekjot.orderprocessing.dto.response.ShippingAddressResponse;
import com.ekjot.orderprocessing.entity.Inventory;
import com.ekjot.orderprocessing.entity.Order;
import com.ekjot.orderprocessing.entity.OrderItem;
import com.ekjot.orderprocessing.entity.ShippingAddress;
import com.ekjot.orderprocessing.enums.FulfillmentStatus;
import com.ekjot.orderprocessing.enums.NotificationType;
import com.ekjot.orderprocessing.enums.OrderStatus;
import com.ekjot.orderprocessing.enums.ProductStatus;
import com.ekjot.orderprocessing.event.OrderEvent;
import com.ekjot.orderprocessing.exception.InvalidOrderStateException;
import com.ekjot.orderprocessing.exception.OrderNotFoundException;
import com.ekjot.orderprocessing.exception.ProductInactiveException;
import com.ekjot.orderprocessing.repository.OrderRepository;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

@Service
public class OrderService {
    private final OrderRepository orderRepository;
    private final InventoryService inventoryService;
    private final CustomerService customerService;
    private final ApplicationEventPublisher eventPublisher;

    private final Counter ordersCreated;

    public OrderService(OrderRepository orderRepository, InventoryService inventoryService, CustomerService customerService, ApplicationEventPublisher eventPublisher, MeterRegistry meterRegistry){
        this.orderRepository = orderRepository;
        this.inventoryService = inventoryService;
        this.customerService = customerService;
        this.eventPublisher = eventPublisher;

        this.ordersCreated = Counter.builder("orders.created").description("Orders placed").register(meterRegistry);
    }

    private ShippingAddress mapToShippingAddress(ShippingAddressRequest shippingAddressRequest){
        return new ShippingAddress(shippingAddressRequest.getName(), shippingAddressRequest.getPhone(), shippingAddressRequest.getLine1(), shippingAddressRequest.getLine2(), shippingAddressRequest.getCity(), shippingAddressRequest.getState(), shippingAddressRequest.getCountry(), shippingAddressRequest.getPincode());
    }

    private ShippingAddressResponse mapToShippingAddressResponse(ShippingAddress shippingAddress){
        if (shippingAddress == null) {
            return null;
        }
        return new ShippingAddressResponse(shippingAddress.getName(), shippingAddress.getPhone(), shippingAddress.getLine1(), shippingAddress.getLine2(), shippingAddress.getCity(), shippingAddress.getState(), shippingAddress.getCountry(), shippingAddress.getPincode());
    }

    private OrderResponse mapToOrderResponse(Order order){
        List<OrderItemResponse> items = new ArrayList<>();
        for(OrderItem item: order.getOrderItems()) {
            items.add(new OrderItemResponse(item.getProductId(), item.getProductName(), item.getQuantity(), item.getUnitPrice(), item.getDiscount(), item.getFinalPrice()));
        }
        return new OrderResponse(order.getId(), order.getCustomerId(), items, order.getStatus(), order.getTotalAmount(), order.getFulfillmentStatus(), mapToShippingAddressResponse(order.getShippingAddress()), order.getCreatedAt());
    }

    @Transactional
    public OrderResponse createOrder(CreateOrderRequest request){
        // Throws CustomerNotFoundException (404) before any stock is reserved
        customerService.getCustomerById(request.getCustomerId());

        Order order = new Order();
        order.setCustomerId(request.getCustomerId());
        order.setStatus(OrderStatus.CREATED);
        order.setShippingAddress(mapToShippingAddress(request.getShippingAddress()));

        BigDecimal totalPrice = BigDecimal.ZERO;

        LocalDateTime time = LocalDateTime.now();

        order.setCreatedAt(time);
        order.setUpdatedAt(time);

        // Each reservation locks its inventory row until commit. Taking the rows in product id order stops two
        // orders for the same products from waiting on each other forever (deadlock)
        List<CreateOrderItemRequest> requestItems = request.getItems().stream()
                .sorted(Comparator.comparing(CreateOrderItemRequest::getProductId))
                .toList();

        for(CreateOrderItemRequest requestItem: requestItems){
            Long productId = requestItem.getProductId();

            Inventory inventoryRecord = inventoryService.reserveStock(productId, requestItem.getQuantity());

            if(inventoryRecord.getProduct().getStatus() != ProductStatus.ACTIVE) {
                throw new ProductInactiveException(productId);
            }

            OrderItem item = new OrderItem();
            item.setProductId(productId);
            item.setProductName(inventoryRecord.getProduct().getName());

            item.setQuantity(requestItem.getQuantity());
            item.setUnitPrice(inventoryRecord.getPrice());
            item.setDiscount(BigDecimal.ZERO);

            BigDecimal finalPrice = item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
            item.setFinalPrice(finalPrice);
            order.addOrderItem(item);
            totalPrice = totalPrice.add(finalPrice);
        }
        order.setTotalAmount(totalPrice);

        orderRepository.save(order);

        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit(){
                ordersCreated.increment();
            }
        });

        eventPublisher.publishEvent(new OrderEvent(request.getCustomerId(), order.getId(), NotificationType.ORDER_CREATED));
        return mapToOrderResponse(order);
    }

    public Order getOrderById(Long orderId){
       return orderRepository.findById(orderId).orElseThrow(() -> new OrderNotFoundException(orderId));
    }

    @Cacheable(cacheNames = "order", key = "#orderId")
    public OrderResponse getOrder(Long orderId){
        return mapToOrderResponse(getOrderById(orderId));
    }

    public List<OrderResponse> getOrders(Long customerId){
        List<Order> orders = orderRepository.findByCustomerId(customerId);
        List<OrderResponse> responses = new ArrayList<>();

        for(Order order: orders){
            responses.add(mapToOrderResponse(order));
        }
        return responses;
    }

    @CacheEvict(cacheNames = "order", key = "#orderId")
    @Transactional
    public void confirmOrder(Long orderId){
        Order order = orderRepository.findById(orderId).orElseThrow(() -> new OrderNotFoundException(orderId));
        if(order.getStatus()!=OrderStatus.CREATED){
            throw new InvalidOrderStateException(orderId, order.getStatus());
        }
        order.setStatus(OrderStatus.CONFIRMED);

        for(OrderItem orderItem: order.getOrderItems()) {
            Long productId = orderItem.getProductId();
            inventoryService.confirmReservation(productId, orderItem.getQuantity());
        }

        order.setUpdatedAt(LocalDateTime.now());
        orderRepository.save(order);
        eventPublisher.publishEvent(new OrderEvent(order.getCustomerId(), order.getId(), NotificationType.ORDER_CONFIRMED));
    }

    @CacheEvict(cacheNames = "order", key = "#orderId")
    @Transactional
    public OrderResponse cancelOrder(Long orderId){
        Order order = getOrderById(orderId);
        if(order.getStatus()!=OrderStatus.CREATED && order.getStatus()!=OrderStatus.CONFIRMED || (order.getStatus() == OrderStatus.CONFIRMED && order.getFulfillmentStatus() != FulfillmentStatus.NOT_SHIPPED)){
            throw new InvalidOrderStateException(orderId, order.getStatus());
        }
        order.setStatus(OrderStatus.CANCELLED);
        order.setUpdatedAt(LocalDateTime.now());
        orderRepository.save(order);
        eventPublisher.publishEvent(new OrderEvent(order.getCustomerId(), order.getId(), NotificationType.ORDER_CANCELLED));

        return mapToOrderResponse(order);
    }

    @CacheEvict(cacheNames = "order", key = "#orderId")
    @Transactional
    public void updateFulfillmentStatus(Long orderId, FulfillmentStatus status){
        Order order = getOrderById(orderId);

        order.setFulfillmentStatus(status);
        order.setUpdatedAt(LocalDateTime.now());

        orderRepository.save(order);
    }

    public List<Order> getStaleOrders(LocalDateTime time){
        return orderRepository.findByStatusAndCreatedAtBefore(OrderStatus.CREATED, time);
    }
}
