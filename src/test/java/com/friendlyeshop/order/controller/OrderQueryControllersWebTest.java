package com.friendlyeshop.order.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.auth.session.SessionResolver;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.exception.UnauthorizedSessionException;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.DeliveryAddressResponse;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.out.OrderItemResponse;
import com.friendlyeshop.order.model.dto.out.OrderPageResponse;
import com.friendlyeshop.order.model.dto.out.OrderSummaryResponse;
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
class OrderQueryControllersWebTest {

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
    void listsPurchasesWithFixedPagination() throws Exception {
        OrderSummaryResponse summary = summary("Mi Tienda", null);
        when(orderQueryService.listPurchases(session, 2))
                .thenReturn(new OrderPageResponse(List.of(summary), 2, 20, 21, 2));

        mockMvc.perform(get("/orders/purchases?page=2").header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page").value(2))
                .andExpect(jsonPath("$.size").value(20))
                .andExpect(jsonPath("$.totalItems").value(21))
                .andExpect(jsonPath("$.totalPages").value(2))
                .andExpect(jsonPath("$.items[0].orderNumber").value("#000001"))
                .andExpect(jsonPath("$.items[0].storeName").value("Mi Tienda"))
                .andExpect(jsonPath("$.items[0].buyerName").doesNotExist());
    }

    @Test
    void listsSalesWithBuyerName() throws Exception {
        OrderSummaryResponse summary = summary(null, "Buyer Name");
        when(orderQueryService.listSales(session, 1))
                .thenReturn(new OrderPageResponse(List.of(summary), 1, 20, 1, 1));

        mockMvc.perform(get("/orders/sales").header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].buyerName").value("Buyer Name"))
                .andExpect(jsonPath("$.items[0].storeName").doesNotExist());
    }

    @Test
    void rejectsInvalidAndNonNumericPage() throws Exception {
        when(orderQueryService.listPurchases(session, 0))
                .thenThrow(new InvalidOrderException("La página debe ser mayor que 0"));

        mockMvc.perform(get("/orders/purchases?page=0").header("Cookie", "session=abc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/orders/purchases?page=abc").header("Cookie", "session=abc"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("validation_error"));
    }

    @Test
    void returnsPurchaseDetail() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderQueryService.purchaseDetail(eq(orderId), any())).thenReturn(detail());

        mockMvc.perform(get("/orders/purchases/" + orderId).header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerRole").value("BUYER"))
                .andExpect(jsonPath("$.permissions[0]").value("RECEIVE"))
                .andExpect(jsonPath("$.orderNumber").value("#000001"))
                .andExpect(jsonPath("$.status").value("SHIPPED"))
                .andExpect(jsonPath("$.items[0].productId").exists())
                .andExpect(jsonPath("$.items[0].name").value("Remera"))
                .andExpect(jsonPath("$.items[0].quantity").value(2))
                .andExpect(jsonPath("$.items[0].unitPrice").value(10.00))
                .andExpect(jsonPath("$.items[0].currency").value("ARS"))
                .andExpect(jsonPath("$.totalsByCurrency[0].total").value(20.00))
                .andExpect(jsonPath("$.deliveryAddress.street").value("Calle"))
                .andExpect(jsonPath("$.deliveryNotes").value("Timbre azul"))
                .andExpect(jsonPath("$.timeline[0].eventType").value("PLACED"))
                .andExpect(jsonPath("$.timeline[0].actorRole").value("BUYER"));
    }

    @Test
    void returnsSaleDetail() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderQueryService.saleDetail(eq(orderId), any())).thenReturn(detail());

        mockMvc.perform(get("/orders/sales/" + orderId).header("Cookie", "session=abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.viewerRole").value("BUYER"));
    }

    @Test
    void mapsUnauthorizedForbiddenAndMissingOrders() throws Exception {
        when(sessionResolver.resolve(null)).thenThrow(new UnauthorizedSessionException("no session"));
        mockMvc.perform(get("/orders/purchases"))
                .andExpect(status().isUnauthorized());

        UUID forbiddenId = UUID.randomUUID();
        when(orderQueryService.purchaseDetail(eq(forbiddenId), any()))
                .thenThrow(new ForbiddenOrderAccessException("forbidden"));
        mockMvc.perform(get("/orders/purchases/" + forbiddenId).header("Cookie", "session=abc"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("forbidden"));

        UUID missingId = UUID.randomUUID();
        when(orderQueryService.saleDetail(eq(missingId), any()))
                .thenThrow(new OrderNotFoundException("missing"));
        mockMvc.perform(get("/orders/sales/" + missingId).header("Cookie", "session=abc"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("order_not_found"));
    }

    private OrderSummaryResponse summary(String storeName, String buyerName) {
        return new OrderSummaryResponse(
                UUID.randomUUID(),
                "#000001",
                Instant.parse("2026-12-01T10:00:00Z"),
                OrderStatus.PLACED,
                List.of(CurrencyTotalResponse.from(Currency.ARS, new BigDecimal("20.00"))),
                1,
                storeName,
                buyerName);
    }

    private OrderDetailResponse detail() {
        return new OrderDetailResponse(
                ActorRole.BUYER,
                List.of(OrderPermission.RECEIVE),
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
