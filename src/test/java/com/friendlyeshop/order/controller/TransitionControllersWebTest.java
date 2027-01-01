package com.friendlyeshop.order.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.auth.session.SessionResolver;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.exception.UnauthorizedSessionException;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.DeliveryAddressResponse;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.out.OrderItemResponse;
import com.friendlyeshop.order.model.dto.out.TimelineEntryResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.service.OrderCreationService;
import com.friendlyeshop.order.service.OrderEditService;
import com.friendlyeshop.order.service.OrderQueryService;
import com.friendlyeshop.order.service.OrderTransitionService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest({PurchaseOrderController.class, SalesOrderController.class})
class TransitionControllersWebTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SessionResolver sessionResolver;

    @MockitoBean
    private OrderCreationService orderCreationService;

    @MockitoBean
    private OrderQueryService orderQueryService;

    @MockitoBean
    private OrderTransitionService orderTransitionService;

    @MockitoBean
    private OrderEditService orderEditService;

    private AuthenticatedSession session;

    @BeforeEach
    void setUp() {
        session = new AuthenticatedSession(UUID.randomUUID(), "user@example.com", "User");
        when(sessionResolver.resolve("session=abc")).thenReturn(session);
    }

    @Test
    void receivesOrder() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderTransitionService.receive(eq(orderId), any())).thenReturn(detail(ActorRole.BUYER));

        mockMvc.perform(post("/orders/purchases/" + orderId + "/receive")
                        .header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SHIPPED"))
                .andExpect(jsonPath("$.viewerRole").value("BUYER"));
    }

    @Test
    void acceptsAndShipsOrder() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderTransitionService.accept(eq(orderId), any()))
                .thenReturn(detail(ActorRole.SELLER));
        when(orderTransitionService.ship(eq(orderId), any()))
                .thenReturn(detail(ActorRole.SELLER));

        mockMvc.perform(post("/orders/sales/" + orderId + "/accept")
                        .header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerRole").value("SELLER"));
        mockMvc.perform(post("/orders/sales/" + orderId + "/ship")
                        .header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.permissions[0]").value("ACCEPT"));
    }

    @Test
    void rejectsWithoutSession() throws Exception {
        when(sessionResolver.resolve(null)).thenThrow(new UnauthorizedSessionException("no session"));

        mockMvc.perform(post("/orders/purchases/" + UUID.randomUUID() + "/receive"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
        mockMvc.perform(post("/orders/sales/" + UUID.randomUUID() + "/accept"))
                .andExpect(status().isUnauthorized());
        mockMvc.perform(post("/orders/sales/" + UUID.randomUUID() + "/ship"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void rejectsForbiddenMissingAndConflict() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderTransitionService.receive(eq(orderId), any()))
                .thenThrow(new ForbiddenOrderAccessException("forbidden"));
        when(orderTransitionService.accept(eq(orderId), any()))
                .thenThrow(new OrderNotFoundException("missing"));
        when(orderTransitionService.ship(eq(orderId), any()))
                .thenThrow(new OrderConflictException("bad state"));

        mockMvc.perform(post("/orders/purchases/" + orderId + "/receive")
                        .header("Cookie", "session=abc"))
                .andExpect(status().isForbidden());
        mockMvc.perform(post("/orders/sales/" + orderId + "/accept")
                        .header("Cookie", "session=abc"))
                .andExpect(status().isNotFound());
        mockMvc.perform(post("/orders/sales/" + orderId + "/ship")
                        .header("Cookie", "session=abc"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("order_conflict"));
    }

    private OrderDetailResponse detail(ActorRole role) {
        List<OrderPermission> permissions = role == ActorRole.BUYER
                ? List.of(OrderPermission.RECEIVE)
                : List.of(OrderPermission.ACCEPT);
        return new OrderDetailResponse(
                role,
                permissions,
                "#000001",
                Instant.parse("2026-12-01T10:00:00Z"),
                OrderStatus.SHIPPED,
                List.of(new OrderItemResponse(
                        UUID.randomUUID(), "Remera", 2, new BigDecimal("10.00"), Currency.ARS)),
                List.of(CurrencyTotalResponse.from(Currency.ARS, new BigDecimal("20.00"))),
                new DeliveryAddressResponse("Calle", "123", "Centro", "1000", "BA"),
                "Timbre azul",
                List.of(new TimelineEntryResponse(
                        OrderStatus.PLACED,
                        Instant.parse("2026-12-01T10:00:00Z"),
                        ActorRole.BUYER)));
    }
}
