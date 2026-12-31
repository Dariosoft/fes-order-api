package com.friendlyeshop.order.controller;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.auth.session.SessionResolver;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.in.EditOrderItemsDetails;
import com.friendlyeshop.order.model.dto.out.OrderPageResponse;
import com.friendlyeshop.order.model.dto.request.EditOrderItemsRequest;
import com.friendlyeshop.order.service.OrderEditService;
import com.friendlyeshop.order.service.OrderQueryService;
import com.friendlyeshop.order.service.OrderTransitionService;
import jakarta.validation.Valid;
import java.util.UUID;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/sales")
public class SalesOrderController {

    private final SessionResolver sessionResolver;

    private final OrderQueryService orderQueryService;

    private final OrderTransitionService orderTransitionService;

    private final OrderEditService orderEditService;

    public SalesOrderController(
            SessionResolver sessionResolver,
            OrderQueryService orderQueryService,
            OrderTransitionService orderTransitionService,
            OrderEditService orderEditService) {
        this.sessionResolver = sessionResolver;
        this.orderQueryService = orderQueryService;
        this.orderTransitionService = orderTransitionService;
        this.orderEditService = orderEditService;
    }

    @GetMapping
    public OrderPageResponse listSales(
            @RequestParam(defaultValue = "1") int page,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderQueryService.listSales(session, page);
    }

    @GetMapping("/{orderId}")
    public OrderDetailResponse saleDetail(
            @PathVariable UUID orderId,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderQueryService.saleDetail(orderId, session);
    }

    @PostMapping("/{orderId}/accept")
    public OrderDetailResponse accept(
            @PathVariable UUID orderId,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderTransitionService.accept(orderId, session);
    }

    @PostMapping("/{orderId}/ship")
    public OrderDetailResponse ship(
            @PathVariable UUID orderId,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderTransitionService.ship(orderId, session);
    }

    @PutMapping("/{orderId}/items")
    public OrderDetailResponse editItems(
            @PathVariable UUID orderId,
            @RequestHeader(value = HttpHeaders.COOKIE, required = false) String cookieHeader,
            @Valid @RequestBody EditOrderItemsRequest request) {
        AuthenticatedSession session = sessionResolver.resolve(cookieHeader);
        return orderEditService.editItems(
                orderId, EditOrderItemsDetails.from(request), session);
    }
}
