package com.friendlyeshop.order.repository;

import com.friendlyeshop.order.model.Order;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface OrderRepository extends JpaRepository<Order, UUID> {

    @Query(value = "SELECT nextval('order_number_seq')", nativeQuery = true)
    long nextOrderNumber();

    Page<Order> findByBuyerAccountId(UUID buyerAccountId, Pageable pageable);

    Page<Order> findByTenantId(UUID tenantId, Pageable pageable);
}
