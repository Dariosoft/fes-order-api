package com.friendlyeshop.order.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.in.DeliveryAddressDetails;
import com.friendlyeshop.order.model.dto.in.OrderCreationDetails;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import jakarta.persistence.EntityManager;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@Testcontainers
class OrderPersistenceIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    void validatesSchemaAndPersistsOrderItemsAndTimeline() {
        long firstNumber = orderRepository.nextOrderNumber();
        long secondNumber = orderRepository.nextOrderNumber();
        assertThat(secondNumber).isGreaterThan(firstNumber);

        UUID tenantId = UUID.randomUUID();
        UUID buyerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        Order order = Order.create(new OrderCreationDetails(
                tenantId,
                buyerId,
                "Buyer Name",
                firstNumber,
                now,
                new DeliveryAddressDetails("Calle", "123", "Centro", "1000", "BA"),
                "Timbre azul",
                List.of(),
                new BigDecimal("20.00"),
                Currency.ARS));
        order.addItem(OrderItem.create(
                order, productId, "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
        order.accept();
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, now.plusSeconds(60));
        orderRepository.saveAndFlush(order);

        entityManager.clear();
        Order loaded = orderRepository.findById(order.getId()).orElseThrow();
        assertThat(loaded.getOrderNumber()).isEqualTo(firstNumber);
        assertThat(loaded.getBuyerAccountId()).isEqualTo(buyerId);
        assertThat(loaded.getBuyerName()).isEqualTo("Buyer Name");
        assertThat(loaded.getDeliveryStreet()).isEqualTo("Calle");
        assertThat(loaded.getDeliveryNotes()).isEqualTo("Timbre azul");
        assertThat(loaded.getVersion()).isZero();
        assertThat(loaded.getStatus()).isEqualTo(OrderStatus.PREPARING);
        assertThat(loaded.getItems()).hasSize(1);
        assertThat(loaded.getItems().getFirst().getName()).isEqualTo("Remera");
        assertThat(loaded.getTimeline()).hasSize(2);
        assertThat(orderRepository.findByBuyerAccountId(buyerId, org.springframework.data.domain.PageRequest.of(0, 20)))
                .hasSize(1);
        assertThat(orderRepository.findByTenantId(tenantId, org.springframework.data.domain.PageRequest.of(0, 20)))
                .hasSize(1);
    }

    @Test
    void rejectsDuplicateOrderNumber() {
        long orderNumber = orderRepository.nextOrderNumber();
        Order first = Order.create(details(orderNumber));
        orderRepository.saveAndFlush(first);
        Order duplicate = Order.create(details(orderNumber));

        assertThatThrownBy(() -> orderRepository.saveAndFlush(duplicate))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    private OrderCreationDetails details(long orderNumber) {
        return new OrderCreationDetails(
                UUID.randomUUID(),
                UUID.randomUUID(),
                "Buyer",
                orderNumber,
                Instant.now(),
                new DeliveryAddressDetails("Calle", "123", "Centro", "1000", "BA"),
                null,
                List.of(),
                null,
                null);
    }
}
