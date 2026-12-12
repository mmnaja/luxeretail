
package com.luxeretail.order.service;

import com.luxeretail.order.client.InventoryClient;
import com.luxeretail.order.client.PaymentClient;
import com.luxeretail.order.client.ProductClient;
import com.luxeretail.order.dto.CreateOrderRequest;
import com.luxeretail.order.dto.OrderItemRequest;
import com.luxeretail.order.dto.OrderResponse;
import com.luxeretail.order.model.CustomerOrder;
import com.luxeretail.order.model.OrderItem;
import com.luxeretail.order.model.OrderStatus;
import com.luxeretail.order.repository.OrderRepository;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

@Service
public class OrderService {

    private final OrderRepository orderRepository;
    private final ProductClient productClient;
    private final InventoryClient inventoryClient;
    private final PaymentClient paymentClient;

    public OrderService(
            OrderRepository orderRepository,
            ProductClient productClient,
            InventoryClient inventoryClient,
            PaymentClient paymentClient) {
        this.orderRepository = orderRepository;
        this.productClient = productClient;
        this.inventoryClient = inventoryClient;
        this.paymentClient = paymentClient;
    }

    public OrderResponse createOrder(CreateOrderRequest request) {

        CustomerOrder order = new CustomerOrder();
        order.setCustomerId(request.getCustomerId());

        BigDecimal total = BigDecimal.ZERO;

        // Retrieve product details and calculate the order total.
        for (OrderItemRequest requestedItem : request.getItems()) {

            ProductClient.ProductResponse product =
                    productClient.getProduct(requestedItem.getProductId());

            if (product == null || product.id() == null
                    || product.name() == null || product.price() == null
                    || product.price().compareTo(BigDecimal.ZERO) < 0) {
                throw new IllegalArgumentException(
                        "Invalid product details for product ID: "
                                + requestedItem.getProductId());
            }

            OrderItem item = new OrderItem(
                    product.id(),
                    product.name(),
                    requestedItem.getQuantity(),
                    product.price()
            );

            order.addItem(item);
            total = total.add(item.getSubtotal());
        }

        order.setTotalAmount(total);
        order.setStatus(OrderStatus.PENDING);
        order = orderRepository.save(order);

        // Reserve stock for every order item.
        List<OrderItem> reservedItems = new ArrayList<>();

        try {
            for (OrderItem item : order.getItems()) {
                inventoryClient.reserveStock(
                        item.getProductId(),
                        item.getQuantity()
                );
                reservedItems.add(item);
            }
        } catch (RuntimeException exception) {
            releaseStock(reservedItems);
            order.setStatus(OrderStatus.REJECTED);
            orderRepository.save(order);
            return OrderResponse.from(order);
        }

        order.setStatus(OrderStatus.INVENTORY_RESERVED);
        orderRepository.save(order);

        // Process payment.
        order.setStatus(OrderStatus.PAYMENT_PROCESSING);
        orderRepository.save(order);

        try {
            PaymentClient.PaymentResponse payment =
                    paymentClient.processPayment(
                            order.getId(),
                            order.getCustomerId(),
                            order.getTotalAmount()
                    );

            if (payment != null
                    && "SUCCESS".equalsIgnoreCase(payment.status())) {
                order.setStatus(OrderStatus.CONFIRMED);
            } else {
                releaseStock(reservedItems);
                order.setStatus(OrderStatus.PAYMENT_FAILED);
            }

        } catch (RuntimeException exception) {
            releaseStock(reservedItems);
            order.setStatus(OrderStatus.PAYMENT_FAILED);
        }

        order = orderRepository.save(order);
        return OrderResponse.from(order);
    }

    public List<OrderResponse> getAllOrders() {
        return orderRepository.findAll()
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    public OrderResponse getOrderById(UUID id) {
        CustomerOrder order = orderRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Order not found: " + id));

        return OrderResponse.from(order);
    }

    public List<OrderResponse> getOrdersByCustomer(Long customerId) {
        return orderRepository.findByCustomerId(customerId)
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    public List<OrderResponse> getOrdersByStatus(OrderStatus status) {
        return orderRepository.findByStatus(status)
                .stream()
                .map(OrderResponse::from)
                .toList();
    }

    public OrderResponse cancelOrder(UUID id) {
        CustomerOrder order = orderRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException("Order not found: " + id));

        if (order.getStatus() != OrderStatus.INVENTORY_RESERVED) {
            throw new IllegalStateException(
                    "Only orders with INVENTORY_RESERVED status can be cancelled");
        }

        releaseStock(order.getItems());
        order.setStatus(OrderStatus.CANCELLED);

        return OrderResponse.from(orderRepository.save(order));
    }

    private void releaseStock(List<OrderItem> items) {
        for (OrderItem item : items) {
            try {
                inventoryClient.releaseStock(
                        item.getProductId(),
                        item.getQuantity()
                );
            } catch (RuntimeException exception) {
                // Continue releasing the remaining items.
            }
        }
    }
}
