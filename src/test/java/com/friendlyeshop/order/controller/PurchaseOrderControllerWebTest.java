package com.friendlyeshop.order.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.auth.session.SessionResolver;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.exception.UnauthorizedSessionException;
import com.friendlyeshop.order.model.dto.in.CreateOrderDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.OrderResponse;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.service.OrderCreationService;
import com.friendlyeshop.order.service.OrderQueryService;
import com.friendlyeshop.order.service.OrderTransitionService;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PurchaseOrderController.class)
class PurchaseOrderControllerWebTest {

    private static final String TENANT_ID = "11111111-1111-1111-1111-111111111111";

    private static final String PRODUCT_ID = "22222222-2222-2222-2222-222222222222";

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

    private AuthenticatedSession session;

    @BeforeEach
    void setUp() {
        session = new AuthenticatedSession(UUID.randomUUID(), "buyer@example.com", "Buyer");
        when(sessionResolver.resolve("session=abc")).thenReturn(session);
    }

    @Test
    void createsOrderAndReturnsNewContract() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderCreationService.create(any(CreateOrderDetails.class), any()))
                .thenReturn(new OrderResponse(
                        orderId,
                        "#000042",
                        OrderStatus.PLACED,
                        List.of(CurrencyTotalResponse.from(Currency.ARS, new BigDecimal("20.00")))));

        mockMvc.perform(post("/orders/purchases")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody(PRODUCT_ID, 2)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.orderNumber").value("#000042"))
                .andExpect(jsonPath("$.status").value("PLACED"))
                .andExpect(jsonPath("$.totalsByCurrency[0].currency").value("ARS"))
                .andExpect(jsonPath("$.totalsByCurrency[0].total").value(20.00));

        verify(sessionResolver).resolve("session=abc");
        verify(orderCreationService).create(any(CreateOrderDetails.class), org.mockito.ArgumentMatchers.eq(session));
    }

    @Test
    void returns401WithoutSession() throws Exception {
        when(sessionResolver.resolve(null)).thenThrow(new UnauthorizedSessionException("no session"));

        mockMvc.perform(post("/orders/purchases")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody(PRODUCT_ID, 1)))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("unauthorized"));

        verifyNoInteractions(orderCreationService);
    }

    @Test
    void returns400WhenBusinessRuleFails() throws Exception {
        when(orderCreationService.create(any(CreateOrderDetails.class), any()))
                .thenThrow(new InvalidOrderException("Stock insuficiente"));

        mockMvc.perform(post("/orders/purchases")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody(PRODUCT_ID, 1)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("invalid_order"));
    }

    @ParameterizedTest
    @MethodSource("invalidBodies")
    void rejectsInvalidRequestWithoutCallingTheService(String requestBody) throws Exception {
        mockMvc.perform(post("/orders/purchases")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(requestBody))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));

        verifyNoInteractions(orderCreationService);
    }

    @Test
    void doesNotAcceptLegacyPurchaseContract() throws Exception {
        String legacyBody = "{\"tenantId\":\"" + TENANT_ID + "\",\"items\":[{"
                + "\"productId\":\"" + PRODUCT_ID + "\",\"quantity\":1,"
                + "\"unitPrice\":10.00,\"currency\":\"ARS\"}]}";

        mockMvc.perform(post("/orders/purchases")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(legacyBody))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(orderCreationService);
    }

    @Test
    void doesNotServeTheControllerWithoutTheOrdersPrefix() throws Exception {
        mockMvc.perform(post("/purchases")
                        .header("Cookie", "session=abc")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(validBody(PRODUCT_ID, 1)))
                .andExpect(status().isNotFound());
    }

    private static Stream<String> invalidBodies() {
        return Stream.of(
                "{\"items\":[]}",
                body(""),
                body("{\"productId\":\"" + PRODUCT_ID + "\",\"quantity\":0}"),
                body("{\"productId\":\"" + PRODUCT_ID + "\",\"quantity\":-1}"),
                body("{\"productId\":\"" + PRODUCT_ID + "\",\"quantity\":1.5}"),
                "{\"tenantId\":\"" + TENANT_ID + "\",\"items\":[{\"productId\":\""
                        + PRODUCT_ID + "\",\"quantity\":1}],"
                        + "\"deliveryAddress\":{\"street\":\"\",\"number\":\"1\","
                        + "\"locality\":\"Centro\",\"postalCode\":\"1000\",\"province\":\"BA\"}}");
    }

    private static String body(String item) {
        return "{\"tenantId\":\"" + TENANT_ID + "\",\"items\":[" + item + "],"
                + "\"deliveryAddress\":{\"street\":\"Calle\",\"number\":\"1\","
                + "\"locality\":\"Centro\",\"postalCode\":\"1000\",\"province\":\"BA\"}}";
    }

    private static String validBody(String productId, int quantity) {
        return body("{\"productId\":\"" + productId + "\",\"quantity\":" + quantity + "}");
    }
}
