package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import org.junit.jupiter.api.Test;

class OrderPermissionServiceTest {

    private final OrderPermissionService service = new OrderPermissionService();

    @Test
    void sellerCanAcceptPlacedOrder() {
        assertThat(service.permissions(ActorRole.SELLER, OrderStatus.PLACED))
                .containsExactly(OrderPermission.ACCEPT);
    }

    @Test
    void sellerCanEditAndShipPreparingOrder() {
        assertThat(service.permissions(ActorRole.SELLER, OrderStatus.PREPARING))
                .containsExactly(OrderPermission.EDIT, OrderPermission.SHIP);
    }

    @Test
    void sellerHasNoActionsOnShippedOrReceived() {
        assertThat(service.permissions(ActorRole.SELLER, OrderStatus.SHIPPED)).isEmpty();
        assertThat(service.permissions(ActorRole.SELLER, OrderStatus.RECEIVED)).isEmpty();
    }

    @Test
    void buyerCanOnlyReceiveShippedOrder() {
        assertThat(service.permissions(ActorRole.BUYER, OrderStatus.SHIPPED))
                .containsExactly(OrderPermission.RECEIVE);
        assertThat(service.permissions(ActorRole.BUYER, OrderStatus.PLACED)).isEmpty();
        assertThat(service.permissions(ActorRole.BUYER, OrderStatus.PREPARING)).isEmpty();
        assertThat(service.permissions(ActorRole.BUYER, OrderStatus.RECEIVED)).isEmpty();
    }
}
