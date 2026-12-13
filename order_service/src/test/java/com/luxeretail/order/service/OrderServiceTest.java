
package com.luxeretail.order.service;

import com.luxeretail.order.client.InventoryClient;
import com.luxeretail.order.client.PaymentClient;
import com.luxeretail.order.client.ProductClient;
import com.luxeretail.order.dto.CreateOrderRequest;
import com.luxeretail.order.dto.OrderItemRequest;
import com.luxeretail.order.dto.OrderResponse;
import com.luxeretail.order.model.CustomerOrder;
import com.luxeretail.order.model.OrderStatus;
import com.luxeretail.order.repository.OrderRepository;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private ProductClient productClient;

    @Mock
    private InventoryClient inventoryClient;

    @Mock
    private PaymentClient paymentClient;

    @InjectMocks
    private OrderService orderService;

    private CreateOrderRequest request;

    @BeforeEach
    void setUp() {
        OrderItemRequest item = new OrderItemRequest();
        item.setProductId(1L);
        item.setQuantity(2);

        request = new CreateOrderRequest();
        request.setCustomerId(100L);
        request.setItems(List.of(item));
    }

    @Test
    void createOrderSuccessfully() {
        when(productClient.getProduct(1L))
                .thenReturn(new ProductClient.ProductResponse(
                        1L, "Wireless Headphones", "Bluetooth headphones",
                        "Electronics", new BigDecimal("15000.00")));

        when(orderRepository.save(any(CustomerOrder.class)))
                .thenAnswer(invocation -> {
                    CustomerOrder order = invocation.getArgument(0);
                    if (order.getId() == null) {
                        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
                    }
                    return order;
                });

        when(paymentClient.processPayment(
                any(UUID.class), eq(100L), any(BigDecimal.class)))
                .thenReturn(new PaymentClient.PaymentResponse(
                        "1", "order-1", 100L, new BigDecimal("30000.00"),
                        "LKR", "SUCCESS", "SIM-123", "Approved"));

        OrderResponse response = orderService.createOrder(request);

        assertNotNull(response);
        assertEquals(OrderStatus.CONFIRMED, response.status());
        assertEquals(new BigDecimal("30000.00"), response.totalAmount());
        assertEquals(1, response.items().size());

        verify(inventoryClient).reserveStock(1L, 2);
        verify(paymentClient).processPayment(
                any(UUID.class), eq(100L), eq(new BigDecimal("30000.00")));
        verify(inventoryClient, never()).releaseStock(anyLong(), anyInt());
    }

    @Test
    void createOrderRejectsInvalidProductDetails() {
        when(productClient.getProduct(1L)).thenReturn(null);

        assertThrows(IllegalArgumentException.class,
                () -> orderService.createOrder(request));

        verify(orderRepository, never()).save(any(CustomerOrder.class));
        verify(inventoryClient, never()).reserveStock(anyLong(), anyInt());
        verify(paymentClient, never()).processPayment(
                any(UUID.class), anyLong(), any(BigDecimal.class));
    }

    @Test
    void createOrderRejectsWhenInventoryReservationFails() {
        when(productClient.getProduct(1L))
                .thenReturn(new ProductClient.ProductResponse(
                        1L, "Wireless Headphones", "Bluetooth headphones",
                        "Electronics", new BigDecimal("15000.00")));

        when(orderRepository.save(any(CustomerOrder.class)))
                .thenAnswer(invocation -> {
                    CustomerOrder order = invocation.getArgument(0);
                    if (order.getId() == null) {
                        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
                    }
                    return order;
                });

        doThrow(new RuntimeException("Insufficient stock"))
                .when(inventoryClient).reserveStock(1L, 2);

        OrderResponse response = orderService.createOrder(request);

        assertEquals(OrderStatus.REJECTED, response.status());

        verify(paymentClient, never()).processPayment(
                any(UUID.class), anyLong(), any(BigDecimal.class));
        verify(inventoryClient, never()).releaseStock(anyLong(), anyInt());
    }

    @Test
    void createOrderReleasesStockWhenPaymentFails() {
        when(productClient.getProduct(1L))
                .thenReturn(new ProductClient.ProductResponse(
                        1L, "Wireless Headphones", "Bluetooth headphones",
                        "Electronics", new BigDecimal("15000.00")));

        when(orderRepository.save(any(CustomerOrder.class)))
                .thenAnswer(invocation -> {
                    CustomerOrder order = invocation.getArgument(0);
                    if (order.getId() == null) {
                        ReflectionTestUtils.setField(order, "id", UUID.randomUUID());
                    }
                    return order;
                });

        when(paymentClient.processPayment(
                any(UUID.class), eq(100L), any(BigDecimal.class)))
                .thenReturn(new PaymentClient.PaymentResponse(
                        "1", "order-1", 100L, new BigDecimal("30000.00"),
                        "LKR", "FAILED", null, "Payment declined"));

        OrderResponse response = orderService.createOrder(request);

        assertEquals(OrderStatus.PAYMENT_FAILED, response.status());

        verify(inventoryClient).reserveStock(1L, 2);
        verify(inventoryClient).releaseStock(1L, 2);
    }
}
