package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.client.account.AccountApiClient;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderFixtures;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.dto.out.OrderPageResponse;
import com.friendlyeshop.order.model.dto.out.OrderSummaryResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;

class OrderQueryServiceTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);

    private final AccountApiClient accountApiClient = mock(AccountApiClient.class);

    private OrderQueryService service;

    private UUID accountId;

    private AuthenticatedSession session;

    @BeforeEach
    void setUp() {
        service = new OrderQueryService(
                orderRepository,
                new OrderTotalCalculator(),
                accountApiClient,
                new OrderPermissionService());
        accountId = UUID.randomUUID();
        session = new AuthenticatedSession(accountId, "user@example.com", "User");
    }

    @Test
    void listsPurchasesForSessionBuyerWithStoreNameAndFixedPagination() {
        UUID tenantId = UUID.randomUUID();
        Order first = order(tenantId, accountId, 1L, "Buyer", "2026-12-01T10:00:00Z");
        Order second = order(tenantId, accountId, 2L, "Buyer", "2026-12-02T10:00:00Z");
        when(orderRepository.findByBuyerAccountId(eq(accountId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(second, first),
                        PageRequest.of(0, 20), 2));
        when(accountApiClient.shopName(tenantId)).thenReturn("Mi Tienda");

        OrderPageResponse page = service.listPurchases(session, 1);

        assertThat(page.page()).isEqualTo(1);
        assertThat(page.size()).isEqualTo(20);
        assertThat(page.totalItems()).isEqualTo(2);
        assertThat(page.items()).hasSize(2);
        OrderSummaryResponse summary = page.items().getFirst();
        assertThat(summary.orderNumber()).isEqualTo("#000002");
        assertThat(summary.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(summary.storeName()).isEqualTo("Mi Tienda");
        assertThat(summary.buyerName()).isNull();
        assertThat(summary.itemCount()).isEqualTo(1);
        assertThat(summary.totalsByCurrency().getFirst().total()).isEqualByComparingTo("20.00");

        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepository).findByBuyerAccountId(eq(accountId), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isZero();
        assertThat(captor.getValue().getPageSize()).isEqualTo(20);
        assertThat(captor.getValue().getSort()).isEqualTo(Sort.by(Sort.Direction.DESC, "createdAt"));
        verify(accountApiClient).shopName(tenantId);
    }

    @Test
    void cachesStoreNamePerRequest() {
        UUID tenantId = UUID.randomUUID();
        Order first = order(tenantId, accountId, 1L, "Buyer", "2026-12-01T10:00:00Z");
        Order second = order(tenantId, accountId, 2L, "Buyer", "2026-12-02T10:00:00Z");
        when(orderRepository.findByBuyerAccountId(eq(accountId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(second, first)));
        when(accountApiClient.shopName(tenantId)).thenReturn("Mi Tienda");

        service.listPurchases(session, 1);

        verify(accountApiClient).shopName(tenantId);
    }

    @Test
    void listsSalesForSessionTenantWithBuyerName() {
        UUID buyerId = UUID.randomUUID();
        Order sale = order(accountId, buyerId, 7L, "Buyer", "2026-12-01T10:00:00Z");
        when(orderRepository.findByTenantId(eq(accountId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(sale), PageRequest.of(1, 20), 21));

        OrderPageResponse page = service.listSales(session, 2);

        assertThat(page.page()).isEqualTo(2);
        OrderSummaryResponse summary = page.items().getFirst();
        assertThat(summary.storeName()).isNull();
        assertThat(summary.buyerName()).isEqualTo("Buyer");
        ArgumentCaptor<Pageable> captor = ArgumentCaptor.forClass(Pageable.class);
        verify(orderRepository).findByTenantId(eq(accountId), captor.capture());
        assertThat(captor.getValue().getPageNumber()).isEqualTo(1);
        assertThat(captor.getValue().getPageSize()).isEqualTo(20);
        verifyNoInteractions(accountApiClient);
    }

    @Test
    void returnsEmptyPageWhenThereAreNoOrders() {
        when(orderRepository.findByBuyerAccountId(eq(accountId), any(Pageable.class)))
                .thenReturn(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));

        OrderPageResponse page = service.listPurchases(session, 1);

        assertThat(page.items()).isEmpty();
        assertThat(page.totalItems()).isZero();
        assertThat(page.totalPages()).isZero();
        assertThat(page.size()).isEqualTo(20);
    }

    @Test
    void rejectsInvalidPageNumber() {
        assertThatThrownBy(() -> service.listPurchases(session, 0))
                .isInstanceOf(InvalidOrderException.class);
        verifyNoInteractions(orderRepository, accountApiClient);
    }

    @Test
    void purchaseDetailForBuyerReturnsFullTimelineAndBuyerPermissions() {
        UUID tenantId = UUID.randomUUID();
        Order order = detailOrder(tenantId, accountId, "Buyer Name", 5L);
        order.accept();
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, Instant.now());
        order.ship();
        order.addTimelineEntry(OrderStatus.SHIPPED, ActorRole.SELLER, Instant.now());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        OrderDetailResponse detail = service.purchaseDetail(order.getId(), session);

        assertThat(detail.viewerRole()).isEqualTo(ActorRole.BUYER);
        assertThat(detail.permissions()).containsExactly(OrderPermission.RECEIVE);
        assertThat(detail.orderNumber()).isEqualTo("#000005");
        assertThat(detail.status()).isEqualTo(OrderStatus.SHIPPED);
        assertThat(detail.items()).hasSize(1);
        assertThat(detail.items().getFirst().name()).isEqualTo("Remera");
        assertThat(detail.items().getFirst().productId()).isNotNull();
        assertThat(detail.items().getFirst().unitPrice()).isEqualByComparingTo("10.00");
        assertThat(detail.totalsByCurrency().getFirst().total()).isEqualByComparingTo("20.00");
        assertThat(detail.deliveryAddress().street()).isEqualTo("Calle");
        assertThat(detail.deliveryNotes()).isEqualTo("Timbre azul");
        assertThat(detail.timeline())
                .extracting(entry -> entry.eventType())
                .containsExactly(
                        OrderStatus.PLACED, OrderStatus.PREPARING, OrderStatus.SHIPPED);
        assertThat(detail.timeline().get(1).actorRole()).isEqualTo(ActorRole.SELLER);
    }

    @Test
    void purchaseDetailAllowsSellerOwnerWithSellerRoleAndPermissions() {
        UUID tenantId = UUID.randomUUID();
        UUID buyerId = UUID.randomUUID();
        Order order = detailOrder(tenantId, buyerId, "Buyer Name", 5L);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
        AuthenticatedSession sellerSession =
                new AuthenticatedSession(tenantId, "seller@example.com", "Seller");

        OrderDetailResponse detail = service.purchaseDetail(order.getId(), sellerSession);

        assertThat(detail.viewerRole()).isEqualTo(ActorRole.SELLER);
        assertThat(detail.permissions()).containsExactly(OrderPermission.ACCEPT);
    }

    @Test
    void sameAccountResolvesBuyerInPurchasesAndSellerInSales() {
        Order order = detailOrder(accountId, accountId, "Both", 9L);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        OrderDetailResponse purchase = service.purchaseDetail(order.getId(), session);
        OrderDetailResponse sale = service.saleDetail(order.getId(), session);

        assertThat(purchase.viewerRole()).isEqualTo(ActorRole.BUYER);
        assertThat(purchase.permissions()).isEmpty();
        assertThat(sale.viewerRole()).isEqualTo(ActorRole.SELLER);
        assertThat(sale.permissions()).containsExactly(OrderPermission.ACCEPT);
    }

    @Test
    void saleDetailRejectsBuyerThatIsNotSeller() {
        UUID tenantId = UUID.randomUUID();
        Order order = detailOrder(tenantId, accountId, "Buyer", 3L);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.saleDetail(order.getId(), session))
                .isInstanceOf(ForbiddenOrderAccessException.class);
    }

    @Test
    void detailRejectsForeignAccountWithoutRevealingOrder() {
        Order order = detailOrder(UUID.randomUUID(), UUID.randomUUID(), "Other", 3L);
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.purchaseDetail(order.getId(), session))
                .isInstanceOf(ForbiddenOrderAccessException.class);
        assertThatThrownBy(() -> service.saleDetail(order.getId(), session))
                .isInstanceOf(ForbiddenOrderAccessException.class);
    }

    @Test
    void detailReportsMissingOrder() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.findById(orderId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.purchaseDetail(orderId, session))
                .isInstanceOf(OrderNotFoundException.class);
        assertThatThrownBy(() -> service.saleDetail(orderId, session))
                .isInstanceOf(OrderNotFoundException.class);
    }

    private Order detailOrder(UUID tenantId, UUID buyerId, String buyerName, long number) {
        Order order = OrderFixtures.placedFor(
                tenantId,
                buyerId,
                buyerName,
                new BigDecimal("20.00"),
                Currency.ARS,
                Instant.parse("2026-12-01T10:00:00Z"),
                number);
        order.addItem(OrderItem.create(
                order, UUID.randomUUID(), "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
        return order;
    }

    private Order order(
            UUID tenantId, UUID buyerId, long number, String buyerName, String createdAt) {
        Order order = OrderFixtures.placed(
                tenantId, new BigDecimal("20.00"), Currency.ARS,
                Instant.parse(createdAt), number);
        order.addItem(OrderItem.create(
                order, UUID.randomUUID(), "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
        return order;
    }
}
