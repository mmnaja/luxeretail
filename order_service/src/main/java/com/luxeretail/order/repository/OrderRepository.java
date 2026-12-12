package com.luxeretail.order.repository;

import com.luxeretail.order.model.CustomerOrder;
import com.luxeretail.order.model.OrderStatus;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface OrderRepository extends JpaRepository<CustomerOrder, UUID> {

    List<CustomerOrder> findByCustomerId(Long customerId);

    List<CustomerOrder> findByStatus(OrderStatus status);
}
