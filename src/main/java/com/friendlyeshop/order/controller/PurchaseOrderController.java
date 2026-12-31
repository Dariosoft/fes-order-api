package com.friendlyeshop.order.controller;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.auth.session.SessionResolver;
import com.friendlyeshop.order.model.dto.in.CreateOrderDetails;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.out.OrderPageResponse;
import com.friendlyeshop.order.model.dto.out.OrderResponse;
import com.friendlyeshop.order.model.dto.request.CreateOrderRequest;
import com.friendlyeshop.order.service.OrderCreationService;
import com.friendlyeshop.order.service.OrderQueryService;
import com.friendlyeshop.order.service.OrderTransitionService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/purchases")
public class PurchaseOrderController {

    private final SessionResolver sessionResolver;

    private final OrderCreationService orderCreationService;

    private final OrderQueryService orderQueryService;

    private final OrderTransitionService orderTransitionService;

    public PurchaseOrderController(
            SessionResolver sessionResolver,
            OrderCreationService orderCreationService,
            OrderQueryService orderQueryService,
            OrderTransitionService orderTransitionService) {
        this.sessionResolver = sessionResolver;
        this.orderCreationService = orderCreationService;
        this.orderQueryService = orderQueryService;
        this.orderTransitionService = orderTransitionService;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public OrderResponse create(
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader,
            @Valid @RequestBody CreateOrderRequest request) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderCreationService.create(CreateOrderDetails.from(request), session);
    }

    @GetMapping
    public OrderPageResponse listPurchases(
            @RequestParam(defaultValue = "1") int page,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderQueryService.listPurchases(session, page);
    }

    @GetMapping("/{orderId}")
    public OrderDetailResponse purchaseDetail(
            @PathVariable UUID orderId,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderQueryService.purchaseDetail(orderId, session);
    }

    @PostMapping("/{orderId}/receive")
    public OrderDetailResponse receive(
            @PathVariable UUID orderId,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderTransitionService.receive(orderId, session);
    }
}
