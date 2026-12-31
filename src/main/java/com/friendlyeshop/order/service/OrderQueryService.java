package com.friendlyeshop.order.service;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.client.account.AccountApiClient;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.out.OrderPageResponse;
import com.friendlyeshop.order.model.dto.out.OrderSummaryResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.repository.OrderRepository;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderQueryService {

    static final int PAGE_SIZE = 20;

    private final OrderRepository orderRepository;

    private final OrderTotalCalculator totalCalculator;

    private final AccountApiClient accountApiClient;

    private final OrderPermissionService permissionService;

    public OrderQueryService(
            OrderRepository orderRepository,
            OrderTotalCalculator totalCalculator,
            AccountApiClient accountApiClient,
            OrderPermissionService permissionService) {
        this.orderRepository = orderRepository;
        this.totalCalculator = totalCalculator;
        this.accountApiClient = accountApiClient;
        this.permissionService = permissionService;
    }

    @Transactional(readOnly = true)
    public OrderPageResponse listPurchases(AuthenticatedSession session, int page) {
        Page<Order> orders = orderRepository.findByBuyerAccountId(
                session.accountId(), pageRequest(page));
        Map<UUID, String> storeNames = new HashMap<>();
        List<OrderSummaryResponse> items = orders.getContent().stream()
                .map(order -> OrderSummaryResponse.from(
                        order,
                        totalCalculator.totalsByCurrency(order),
                        storeName(order.getTenantId(), storeNames),
                        null))
                .toList();
        return OrderPageResponse.from(items, orders);
    }

    @Transactional(readOnly = true)
    public OrderPageResponse listSales(AuthenticatedSession session, int page) {
        Page<Order> orders = orderRepository.findByTenantId(session.accountId(), pageRequest(page));
        List<OrderSummaryResponse> items = orders.getContent().stream()
                .map(order -> OrderSummaryResponse.from(
                        order,
                        totalCalculator.totalsByCurrency(order),
                        null,
                        order.getBuyerName()))
                .toList();
        return OrderPageResponse.from(items, orders);
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse purchaseDetail(UUID orderId, AuthenticatedSession session) {
        Order order = findOrder(orderId);
        boolean isBuyer = order.getBuyerAccountId().equals(session.accountId());
        boolean isSeller = order.getTenantId().equals(session.accountId());
        if (!isBuyer && !isSeller) {
            throw new ForbiddenOrderAccessException("No tenés acceso a este pedido");
        }
        ActorRole role = isBuyer ? ActorRole.BUYER : ActorRole.SELLER;
        return detailResponse(order, role);
    }

    @Transactional(readOnly = true)
    public OrderDetailResponse saleDetail(UUID orderId, AuthenticatedSession session) {
        Order order = findOrder(orderId);
        if (!order.getTenantId().equals(session.accountId())) {
            throw new ForbiddenOrderAccessException("No tenés acceso a este pedido");
        }
        return detailResponse(order, ActorRole.SELLER);
    }

    private Order findOrder(UUID orderId) {
        return orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Pedido no encontrado"));
    }

    private OrderDetailResponse detailResponse(Order order, ActorRole role) {
        return OrderDetailResponse.from(
                order,
                role,
                permissionService.permissions(role, order.getStatus()),
                totalCalculator.totalsByCurrency(order));
    }

    private String storeName(UUID tenantId, Map<UUID, String> cache) {
        return cache.computeIfAbsent(tenantId, accountApiClient::shopName);
    }

    private static Pageable pageRequest(int page) {
        if (page < 1) {
            throw new InvalidOrderException("La página debe ser mayor que 0");
        }
        return PageRequest.of(
                page - 1, PAGE_SIZE, Sort.by(Sort.Direction.DESC, "createdAt"));
    }
}
