package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderFixtures;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.OptimisticLockingFailureException;

class OrderTransitionServiceTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);

    private final OrderEventMetrics metrics = mock(OrderEventMetrics.class);

    private OrderTransitionService service;

    private UUID tenantId;

    private UUID buyerId;

    private AuthenticatedSession sellerSession;

    private AuthenticatedSession buyerSession;

    private AuthenticatedSession strangerSession;

    @BeforeEach
    void setUp() {
        service = new OrderTransitionService(
                orderRepository,
                new OrderPermissionService(),
                new OrderTotalCalculator(),
                metrics);
        tenantId = UUID.randomUUID();
        buyerId = UUID.randomUUID();
        sellerSession = new AuthenticatedSession(tenantId, "seller@example.com", "Seller");
        buyerSession = new AuthenticatedSession(buyerId, "buyer@example.com", "Buyer");
        strangerSession = new AuthenticatedSession(UUID.randomUUID(), "other@example.com", "Other");
    }

    @Test
    void acceptMovesPlacedToPreparingWithSellerMilestone() {
        Order order = order();
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        OrderDetailResponse detail = service.accept(order.getId(), sellerSession);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.PREPARING);
        assertThat(detail.viewerRole()).isEqualTo(ActorRole.SELLER);
        assertThat(detail.permissions())
                .containsExactly(OrderPermission.EDIT, OrderPermission.SHIP);
        assertThat(detail.timeline())
                .extracting(entry -> entry.eventType())
                .containsExactly(OrderStatus.PLACED, OrderStatus.PREPARING);
        assertThat(detail.timeline().get(1).actorRole()).isEqualTo(ActorRole.SELLER);
        verify(orderRepository, times(2)).saveAndFlush(order);
        verify(metrics).transitionApplied(OrderStatus.PREPARING);
    }

    @Test
    void acceptRejectsForeignSellerAndWrongState() {
        Order order = order();
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.accept(order.getId(), strangerSession))
                .isInstanceOf(ForbiddenOrderAccessException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);

        order.accept();
        assertThatThrownBy(() -> service.accept(order.getId(), sellerSession))
                .isInstanceOf(OrderConflictException.class);
        assertThat(order.getTimeline()).hasSize(1);
        verify(metrics, times(2)).transitionRejected(OrderStatus.PREPARING);
    }

    @Test
    void shipMovesPreparingToShippedAndBlocksReceived() {
        Order order = order();
        order.accept();
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, Instant.now());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        OrderDetailResponse detail = service.ship(order.getId(), sellerSession);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(detail.permissions()).isEmpty();
        assertThat(detail.timeline())
                .extracting(entry -> entry.eventType())
                .containsExactly(OrderStatus.PLACED, OrderStatus.PREPARING, OrderStatus.SHIPPED);
        assertThat(detail.timeline().get(2).actorRole()).isEqualTo(ActorRole.SELLER);

        order.receive();
        assertThatThrownBy(() -> service.ship(order.getId(), sellerSession))
                .isInstanceOf(OrderConflictException.class);
    }

    @Test
    void shipRejectsNonSellerAndPlacedOrder() {
        Order order = order();
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.ship(order.getId(), strangerSession))
                .isInstanceOf(ForbiddenOrderAccessException.class);
        assertThatThrownBy(() -> service.ship(order.getId(), sellerSession))
                .isInstanceOf(OrderConflictException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.PLACED);
    }

    @Test
    void receiveMovesShippedToReceivedWithBuyerMilestone() {
        Order order = order();
        order.accept();
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, Instant.now());
        order.ship();
        order.addTimelineEntry(OrderStatus.SHIPPED, ActorRole.SELLER, Instant.now());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        OrderDetailResponse detail = service.receive(order.getId(), buyerSession);

        assertThat(order.getStatus()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(detail.viewerRole()).isEqualTo(ActorRole.BUYER);
        assertThat(detail.permissions()).isEmpty();
        assertThat(detail.timeline().getLast().eventType()).isEqualTo(OrderStatus.RECEIVED);
        assertThat(detail.timeline().getLast().actorRole()).isEqualTo(ActorRole.BUYER);
        assertThat(order.isTerminal()).isTrue();
    }

    @Test
    void receiveRejectsNonBuyerAndWrongState() {
        Order order = order();
        order.accept();
        order.ship();
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.receive(order.getId(), sellerSession))
                .isInstanceOf(ForbiddenOrderAccessException.class);
        assertThatThrownBy(() -> service.receive(order.getId(), strangerSession))
                .isInstanceOf(ForbiddenOrderAccessException.class);
        assertThat(order.getStatus()).isEqualTo(OrderStatus.SHIPPED);

        order.receive();
        assertThatThrownBy(() -> service.receive(order.getId(), buyerSession))
                .isInstanceOf(OrderConflictException.class);
        assertThat(order.getTimeline()).hasSize(1);
        verify(metrics, times(3)).transitionRejected(OrderStatus.RECEIVED);
    }

    @Test
    void reportsMissingOrder() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.accept(orderId, sellerSession))
                .isInstanceOf(OrderNotFoundException.class);
        verifyNoInteractions(metrics);
    }

    @Test
    void propagatesOptimisticLockingConflict() {
        Order order = order();
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        when(orderRepository.saveAndFlush(any(Order.class)))
                .thenThrow(new OptimisticLockingFailureException("concurrent"));

        assertThatThrownBy(() -> service.accept(order.getId(), sellerSession))
                .isInstanceOf(OptimisticLockingFailureException.class);
    }

    private Order order() {
        Order order = OrderFixtures.placedFor(
                tenantId,
                buyerId,
                "Buyer",
                new BigDecimal("20.00"),
                Currency.ARS,
                Instant.parse("2026-12-01T10:00:00Z"),
                1L);
        order.addItem(OrderItem.create(
                order, UUID.randomUUID(), "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
        return order;
    }
}
