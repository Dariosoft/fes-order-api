package com.friendlyeshop.order.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.auth.session.SessionResolver;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.exception.UnauthorizedSessionException;
import com.friendlyeshop.order.model.dto.in.EditOrderItemsDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.DeliveryAddressResponse;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.out.OrderItemResponse;
import com.friendlyeshop.order.model.dto.out.TimelineEntryResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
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
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(SalesOrderController.class)
class EditOrderItemsControllerWebTest {

    private static final String PRODUCT_A = "22222222-2222-2222-2222-222222222222";

    private static final String PRODUCT_B = "33333333-3333-3333-3333-333333333333";

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private SessionResolver sessionResolver;

    @MockitoBean
    private OrderQueryService orderQueryService;

    @MockitoBean
    private OrderTransitionService orderTransitionService;

    @MockitoBean
    private OrderEditService orderEditService;

    private AuthenticatedSession session;

    private UUID orderId;

    @BeforeEach
    void setUp() {
        session = new AuthenticatedSession(UUID.randomUUID(), "seller@example.com", "Seller");
        orderId = UUID.randomUUID();
        when(sessionResolver.resolve("session=abc")).thenReturn(session);
    }

    @Test
    void editsItemsAndReturnsUpdatedDetail() throws Exception {
        UUID productA = UUID.fromString(PRODUCT_A);
        UUID productB = UUID.fromString(PRODUCT_B);
        OrderDetailResponse response = new OrderDetailResponse(
                ActorRole.SELLER,
                List.of(OrderPermission.EDIT, OrderPermission.SHIP),
                "#000001",
                Instant.parse("2026-12-01T10:00:00Z"),
                OrderStatus.PREPARING,
                List.of(
                        new OrderItemResponse(productA, "Remera", 3,
                                new BigDecimal("10.00"), Currency.ARS),
                        new OrderItemResponse(productB, "Gorra", 2,
                                new BigDecimal("5.00"), Currency.USD)),
                List.of(
                        CurrencyTotalResponse.from(Currency.ARS, new BigDecimal("30.00")),
                        CurrencyTotalResponse.from(Currency.USD, new BigDecimal("10.00"))),
                new DeliveryAddressResponse("Calle", "123", "Centro", "1000", "BA"),
                "Timbre azul",
                List.of(
                        new TimelineEntryResponse(OrderStatus.PLACED,
                                Instant.parse("2026-12-01T10:00:00Z"), ActorRole.BUYER),
                        new TimelineEntryResponse(OrderStatus.PREPARING,
                                Instant.parse("2026-12-01T11:00:00Z"), ActorRole.SELLER)));
        when(orderEditService.editItems(eq(orderId), any(EditOrderItemsDetails.class), eq(session)))
                .thenReturn(response);

        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":\"" + PRODUCT_A
                                + "\",\"quantity\":3},{\"productId\":\"" + PRODUCT_B
                                + "\",\"quantity\":2}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerRole").value("SELLER"))
                .andExpect(jsonPath("$.permissions[0]").value("EDIT"))
                .andExpect(jsonPath("$.permissions[1]").value("SHIP"))
                .andExpect(jsonPath("$.items[1].productId").value(PRODUCT_B))
                .andExpect(jsonPath("$.items[1].currency").value("USD"))
                .andExpect(jsonPath("$.totalsByCurrency.length()").value(2))
                .andExpect(jsonPath("$.totalsByCurrency[1].currency").value("USD"))
                .andExpect(jsonPath("$.timeline[1].eventType").value("PREPARING"));
    }

    @Test
    void rejectsInvalidEditBodies() throws Exception {
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":\"" + PRODUCT_A
                                + "\",\"quantity\":0}]}"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":\"" + PRODUCT_A
                                + "\",\"quantity\":1.5}]}"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rejectsBusinessErrors() throws Exception {
        String body = "{\"items\":[{\"productId\":\"" + PRODUCT_A
                + "\",\"quantity\":1}]}";
        when(orderEditService.editItems(eq(orderId), any(), any()))
                .thenThrow(new InvalidOrderException("no stock"));
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_order"));

        when(orderEditService.editItems(eq(orderId), any(), any()))
                .thenThrow(new ForbiddenOrderAccessException("forbidden"));
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isForbidden());

        when(orderEditService.editItems(eq(orderId), any(), any()))
                .thenThrow(new OrderNotFoundException("missing"));
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isNotFound());

        when(orderEditService.editItems(eq(orderId), any(), any()))
                .thenThrow(new OrderConflictException("bad state"));
        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("order_conflict"));
    }

    @Test
    void rejectsWithoutSession() throws Exception {
        when(sessionResolver.resolve(null)).thenThrow(new UnauthorizedSessionException("no session"));

        mockMvc.perform(put("/orders/sales/" + orderId + "/items")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"items\":[{\"productId\":\"" + PRODUCT_A
                                + "\",\"quantity\":1}]}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));
    }
}
