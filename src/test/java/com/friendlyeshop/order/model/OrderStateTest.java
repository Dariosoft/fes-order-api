package com.friendlyeshop.order.model;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class OrderStateTest {

    private Order order;

    @BeforeEach
    void setUp() {
        order = OrderFixtures.placed(UUID.randomUUID(), Instant.now(), 1);
    }

    @Test
    void advancesThroughTheNewTimeline() {
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);

        order.accept();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);

        order.ship();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);

        order.receive();
        assertThat(order.getStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(order.isTerminal()).isTrue();
    }

    @Test
    void rejectsOutOfOrderTransitions() {
        assertThatThrownBy(order::ship).isInstanceOf(OrderConflictException.class);
        assertThatThrownBy(order::receive).isInstanceOf(OrderConflictException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void treatsReceivedAsTerminal() {
        order.accept();
        order.ship();
        order.receive();

        assertThatThrownBy(order::accept).isInstanceOf(OrderConflictException.class);
        assertThatThrownBy(order::ship).isInstanceOf(OrderConflictException.class);
        assertThatThrownBy(order::receive).isInstanceOf(OrderConflictException.class);
    }
}
