package com.ekjot.orderprocessing;

import com.ekjot.orderprocessing.dto.request.CreateOrderItemRequest;
import com.ekjot.orderprocessing.dto.request.CreateOrderRequest;
import com.ekjot.orderprocessing.dto.request.ShippingAddressRequest;
import com.ekjot.orderprocessing.entity.Customer;
import com.ekjot.orderprocessing.entity.Inventory;
import com.ekjot.orderprocessing.entity.Product;
import com.ekjot.orderprocessing.enums.ProductStatus;
import com.ekjot.orderprocessing.exception.InsufficientInventoryException;
import com.ekjot.orderprocessing.repository.CustomerRepository;
import com.ekjot.orderprocessing.repository.InventoryRepository;
import com.ekjot.orderprocessing.repository.OrderRepository;
import com.ekjot.orderprocessing.repository.ProductRepository;
import com.ekjot.orderprocessing.scheduler.OutboxPublisher;
import com.ekjot.orderprocessing.service.OrderService;
import org.junit.jupiter.api.RepeatedTest;
import org.junit.jupiter.api.RepetitionInfo;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;

// Fires many orders at one product at the same moment and checks that stock is never oversold.
// Needs a local PostgreSQL database called order_processing_test; its tables are dropped afterwards.
// Kafka and Redis are not needed.
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/order_processing_test",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.show-sql=false",
        "spring.cache.type=none",
        "spring.kafka.listener.auto-startup=false",
        "logging.level.org.hibernate.SQL=WARN",
        "logging.level.org.hibernate.orm.jdbc.bind=WARN"
})
class OrderConcurrencyTest {

    private static final int STOCK = 50;
    private static final int REQUESTS = 200;
    private static final int THREADS = 32;

    @Autowired private OrderService orderService;
    @Autowired private CustomerRepository customerRepository;
    @Autowired private ProductRepository productRepository;
    @Autowired private InventoryRepository inventoryRepository;
    @Autowired private OrderRepository orderRepository;

    // Not part of this test, and would try to reach Kafka
    @MockitoBean private OutboxPublisher outboxPublisher;

    @RepeatedTest(5)
    void concurrentOrdersNeverOversell(RepetitionInfo run) throws Exception {
        Long customerId = newCustomer(run.getCurrentRepetition());
        Long productId = newProductWithStock(STOCK);
        long ordersBefore = orderRepository.count();

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        CountDownLatch start = new CountDownLatch(1);
        List<Future<String>> results = new ArrayList<>();
        for (int i = 0; i < REQUESTS; i++) {
            results.add(pool.submit(() -> {
                start.await();
                try {
                    orderService.createOrder(oneUnitOrder(customerId, productId));
                    return "placed";
                } catch (OptimisticLockingFailureException e) {
                    return "conflict";
                } catch (InsufficientInventoryException e) {
                    return "soldOut";
                }
            }));
        }

        long startedAt = System.nanoTime();
        start.countDown();
        int placed = 0, conflicts = 0, soldOut = 0;
        for (Future<String> result : results) {
            // Any other exception makes get() throw, which fails the test
            switch (result.get(60, TimeUnit.SECONDS)) {
                case "placed" -> placed++;
                case "conflict" -> conflicts++;
                default -> soldOut++;
            }
        }
        long millis = (System.nanoTime() - startedAt) / 1_000_000;
        pool.shutdown();

        Inventory inventory = inventoryRepository.findByProductId(productId).orElseThrow();
        System.out.printf("RESULT run=%d requests=%d stock=%d placed=%d conflicts=%d soldOut=%d available=%d reserved=%d millis=%d%n",
                run.getCurrentRepetition(), REQUESTS, STOCK, placed, conflicts, soldOut,
                inventory.getAvailableQuantity(), inventory.getReservedQuantity(), millis);

        // More requests than stock, so every unit should sell and everyone else should hear "sold out"
        assertEquals(STOCK, placed);
        assertEquals(0, conflicts);
        assertEquals(placed, inventory.getReservedQuantity());
        assertEquals(STOCK - placed, inventory.getAvailableQuantity());
        assertEquals(placed, orderRepository.count() - ordersBefore);
    }

    // Orders listing the same two products in opposite order must not deadlock
    @Test
    void oppositeItemOrderDoesNotDeadlock() throws Exception {
        Long customerId = newCustomer(100);
        Long first = newProductWithStock(REQUESTS);
        Long second = newProductWithStock(REQUESTS);

        ExecutorService pool = Executors.newFixedThreadPool(THREADS);
        List<Future<?>> results = new ArrayList<>();
        for (int i = 0; i < REQUESTS; i++) {
            CreateOrderRequest request = oneUnitOrder(customerId, first);
            List<CreateOrderItemRequest> items = new ArrayList<>(request.getItems());
            items.add(oneUnitOrder(customerId, second).getItems().get(0));
            if (i % 2 == 0) {
                Collections.reverse(items);
            }
            request.setItems(items);
            results.add(pool.submit(() -> orderService.createOrder(request)));
        }
        for (Future<?> result : results) {
            result.get(60, TimeUnit.SECONDS);
        }
        pool.shutdown();

        assertEquals(0, inventoryRepository.findByProductId(first).orElseThrow().getAvailableQuantity());
        assertEquals(0, inventoryRepository.findByProductId(second).orElseThrow().getAvailableQuantity());
    }

    private Long newCustomer(int run) {
        Customer customer = new Customer();
        customer.setName("Test Customer");
        customer.setEmail("concurrency-" + run + "@example.com");
        customer.setPhone("0000000000");
        customer.setCreatedAt(LocalDateTime.now());
        return customerRepository.save(customer).getId();
    }

    private Long newProductWithStock(int stock) {
        Product product = new Product();
        product.setName("Test Product");
        product.setStatus(ProductStatus.ACTIVE);
        product = productRepository.save(product);

        Inventory inventory = new Inventory();
        inventory.setProduct(product);
        inventory.setAvailableQuantity(stock);
        inventory.setReservedQuantity(0);
        inventory.setPrice(BigDecimal.TEN);
        inventoryRepository.save(inventory);
        return product.getId();
    }

    private CreateOrderRequest oneUnitOrder(Long customerId, Long productId) {
        CreateOrderItemRequest item = new CreateOrderItemRequest();
        item.setProductId(productId);
        item.setQuantity(1);

        ShippingAddressRequest address = new ShippingAddressRequest();
        address.setName("Test");
        address.setPhone("0000000000");
        address.setLine1("Line 1");
        address.setCity("City");
        address.setState("State");
        address.setCountry("Country");
        address.setPincode("000000");

        CreateOrderRequest request = new CreateOrderRequest();
        request.setCustomerId(customerId);
        request.setItems(List.of(item));
        request.setShippingAddress(address);
        return request;
    }
}
