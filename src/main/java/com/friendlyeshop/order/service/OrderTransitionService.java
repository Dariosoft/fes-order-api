package com.friendlyeshop.order.service;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.repository.OrderRepository;
import java.time.Instant;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderTransitionService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderTransitionService.class);

    private final OrderRepository orderRepository;

    private final OrderPermissionService permissionService;

    private final OrderTotalCalculator totalCalculator;

    private final OrderEventMetrics metrics;

    public OrderTransitionService(
            OrderRepository orderRepository,
            OrderPermissionService permissionService,
            OrderTotalCalculator totalCalculator,
            OrderEventMetrics metrics) {
        this.orderRepository = orderRepository;
        this.permissionService = permissionService;
        this.totalCalculator = totalCalculator;
        this.metrics = metrics;
    }

    @Transactional
    public OrderDetailResponse accept(UUID orderId, AuthenticatedSession session) {
        Order order = loadOrder(orderId);
        if (!order.getTenantId().equals(session.accountId())) {
            reject(OrderStatus.PREPARING, orderId, "seller ownership required");
        }
        return applyTransition(order, OrderStatus.PREPARING, ActorRole.SELLER, order::accept);
    }

    @Transactional
    public OrderDetailResponse ship(UUID orderId, AuthenticatedSession session) {
        Order order = loadOrder(orderId);
        if (!order.getTenantId().equals(session.accountId())) {
            reject(OrderStatus.SHIPPED, orderId, "seller ownership required");
        }
        return applyTransition(order, OrderStatus.SHIPPED, ActorRole.SELLER, order::ship);
    }

    @Transactional
    public OrderDetailResponse receive(UUID orderId, AuthenticatedSession session) {
        Order order = loadOrder(orderId);
        if (!order.getBuyerAccountId().equals(session.accountId())) {
            reject(OrderStatus.RECEIVED, orderId, "buyer ownership required");
        }
        return applyTransition(order, OrderStatus.RECEIVED, ActorRole.BUYER, order::receive);
    }

    private OrderDetailResponse applyTransition(
            Order order, OrderStatus target, ActorRole actorRole, Runnable transition) {
        try {
            transition.run();
        } catch (OrderConflictException exception) {
            LOG.warn(
                    "Rejected transition orderId={} orderNumber={} target={} reason={}",
                    order.getId(), order.formattedOrderNumber(), target, exception.getMessage());
            metrics.transitionRejected(target);
            throw exception;
        }
        orderRepository.saveAndFlush(order);
        order.addTimelineEntry(target, actorRole, Instant.now());
        orderRepository.saveAndFlush(order);
        metrics.transitionApplied(target);
        LOG.info(
                "Applied transition orderId={} orderNumber={} target={} actorRole={}",
                order.getId(), order.formattedOrderNumber(), target, actorRole);
        return OrderDetailResponse.from(
                order,
                actorRole,
                permissionService.permissions(actorRole, order.getStatus()),
                totalCalculator.totalsByCurrency(order));
    }

    private Order loadOrder(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Pedido no encontrado"));
    }

    private void reject(OrderStatus target, UUID orderId, String reason) {
        metrics.transitionRejected(target);
        LOG.warn("Rejected transition orderId={} target={} reason={}", orderId, target, reason);
        throw new ForbiddenOrderAccessException("No tenés permiso para operar sobre este pedido");
    }
}
