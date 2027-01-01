package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.client.catalog.CatalogApiClient;
import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.outbox.model.OutboxDelivery;
import com.friendlyeshop.order.messaging.outbox.model.OutboxMessage;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxMessageRepository;
import com.friendlyeshop.order.messaging.rabbit.codec.OrderPlacedMessageCodec;
import com.friendlyeshop.order.messaging.rabbit.model.dto.OrderPlacedMessage;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.dto.in.CreateOrderDetails;
import com.friendlyeshop.order.model.dto.in.DeliveryAddressDetails;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.OrderResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.json.JsonMapper;

class OrderCreationServiceTest {

    private final CatalogApiClient catalogApiClient = mock(CatalogApiClient.class);

    private final OrderNumberService orderNumberService = mock(OrderNumberService.class);

    private final OrderRepository orderRepository = mock(OrderRepository.class);

    private final OutboxMessageRepository outboxMessageRepository =
            mock(OutboxMessageRepository.class);

    private final OutboxDeliveryRepository outboxDeliveryRepository =
            mock(OutboxDeliveryRepository.class);

    private final OrderEventMetrics metrics = mock(OrderEventMetrics.class);

    private final OrderPlacedMessageCodec codec =
            new OrderPlacedMessageCodec(JsonMapper.builder().build());

    private OrderCreationService service;

    private UUID tenantId;

    private UUID buyerId;

    private AuthenticatedSession session;

    private UUID productA;

    private UUID productB;

    @BeforeEach
    void setUp() {
        service = new OrderCreationService(
                catalogApiClient,
                orderNumberService,
                new OrderTotalCalculator(),
                orderRepository,
                outboxMessageRepository,
                outboxDeliveryRepository,
                codec,
                metrics);
        tenantId = UUID.randomUUID();
        buyerId = UUID.randomUUID();
        session = new AuthenticatedSession(buyerId, "buyer@example.com", "Buyer Name");
        productA = UUID.randomUUID();
        productB = UUID.randomUUID();
        when(orderNumberService.next()).thenReturn(42L);
    }

    @Test
    void createsPlacedOrderWithSnapshotTimelineAndOutbox() {
        givenProduct(productA, "Remera", "10.00", Currency.ARS, 5);

        OrderResponse response = service.create(
                details(List.of(new RequestedItemDetails(productA, 2))), session);

        assertThat(response.orderNumber()).isEqualTo("#000042");
        assertThat(response.status()).isEqualTo(OrderStatus.PLACED);
        assertThat(response.totalsByCurrency()).hasSize(1);
        assertThat(response.totalsByCurrency().getFirst().total()).isEqualByComparingTo("20.00");

        ArgumentCaptor<Order> orderCaptor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(orderCaptor.capture());
        Order saved = orderCaptor.getValue();
        assertThat(saved.getStatus()).isEqualTo(OrderStatus.PLACED);
        assertThat(saved.getOrderNumber()).isEqualTo(42L);
        assertThat(saved.getBuyerAccountId()).isEqualTo(buyerId);
        assertThat(saved.getBuyerName()).isEqualTo("Buyer Name");
        assertThat(saved.getTenantId()).isEqualTo(tenantId);
        assertThat(saved.getDeliveryStreet()).isEqualTo("Calle");
        assertThat(saved.getDeliveryNotes()).isEqualTo("Timbre azul");
        assertThat(saved.getItems()).hasSize(1);
        assertThat(saved.getItems().getFirst().getName()).isEqualTo("Remera");
        assertThat(saved.getItems().getFirst().getUnitPrice()).isEqualByComparingTo("10.00");
        assertThat(saved.getTimeline()).hasSize(1);
        assertThat(saved.getTimeline().getFirst().getEventType()).isEqualTo(OrderStatus.PLACED);
        assertThat(saved.getTimeline().getFirst().getActorRole()).isEqualTo(ActorRole.BUYER);
        assertThat(saved.getTotal()).isEqualByComparingTo("20.00");
        assertThat(saved.getCurrency()).isEqualTo(Currency.ARS);

        OutboxMessage outbox = capturedOutbox();
        assertThat(outbox.getEventType()).isEqualTo(MessagingNames.ORDER_PLACED_EVENT);
        assertThat(outbox.getAggregateId()).isEqualTo(saved.getId());
        OrderPlacedMessage message = codec.decode(outbox.getPayload());
        assertThat(message.orderNumber()).isEqualTo("#000042");
        assertThat(message.totalsByCurrency()).hasSize(1);
        assertThat(message.total()).isEqualByComparingTo("20.00");
        assertThat(message.currency()).isEqualTo(Currency.ARS);
        assertDeliveriesFor(outbox.getMessageId());
        verify(metrics).orderCreated();
    }

    @Test
    void allowsMixedCurrenciesAndLeavesLegacyTotalsNull() {
        givenProduct(productA, "Remera", "10.00", Currency.ARS, 5);
        givenProduct(productB, "Gorra", "4.00", Currency.USD, 5);

        OrderResponse response = service.create(
                details(List.of(
                        new RequestedItemDetails(productA, 1),
                        new RequestedItemDetails(productB, 2))), session);

        assertThat(response.totalsByCurrency())
                .extracting(CurrencyTotalResponse::currency)
                .containsExactly(Currency.ARS, Currency.USD);
        assertThat(response.totalsByCurrency().get(1).total()).isEqualByComparingTo("8.00");
        Order saved = capturedOrder();
        assertThat(saved.getTotal()).isNull();
        assertThat(saved.getCurrency()).isNull();
        OrderPlacedMessage message = codec.decode(capturedOutbox().getPayload());
        assertThat(message.totalsByCurrency()).hasSize(2);
        assertThat(message.total()).isNull();
        assertThat(message.currency()).isNull();
    }

    @Test
    void roundsHalfUpTotals() {
        givenProduct(productA, "Remera", "10.005", Currency.ARS, 5);

        OrderResponse response = service.create(
                details(List.of(new RequestedItemDetails(productA, 3))), session);

        assertThat(response.totalsByCurrency().getFirst().total()).isEqualByComparingTo("30.02");
    }

    @Test
    void skipsStockValidationWhenProductHasNoConfiguredStock() {
        givenProduct(productA, "Remera", "10.00", Currency.ARS, null);

        OrderResponse response = service.create(
                details(List.of(new RequestedItemDetails(productA, 100))), session);

        assertThat(response.status()).isEqualTo(OrderStatus.PLACED);
        verify(orderRepository).save(any(Order.class));
    }

    @Test
    void rejectsMissingProductWithoutPersisting() {
        when(catalogApiClient.product(productA, tenantId)).thenReturn(Optional.empty());

        assertRejected(List.of(new RequestedItemDetails(productA, 1)));
    }

    @Test
    void rejectsForeignProductWithoutPersisting() {
        when(catalogApiClient.product(productA, tenantId)).thenReturn(Optional.of(
                product(productA, UUID.randomUUID(), "Remera", "10.00", Currency.ARS, 5)));

        assertRejected(List.of(new RequestedItemDetails(productA, 1)));
    }

    @Test
    void rejectsInsufficientStockWithoutPersisting() {
        givenProduct(productA, "Remera", "10.00", Currency.ARS, 1);

        assertRejected(List.of(new RequestedItemDetails(productA, 2)));
    }

    @Test
    void rejectsDuplicateProductsWithoutCallingCatalog() {
        assertRejected(List.of(
                new RequestedItemDetails(productA, 1),
                new RequestedItemDetails(productA, 2)));
        verifyNoInteractions(catalogApiClient);
    }

    @Test
    void rejectsEmptyItemsAndIncompleteAddress() {
        assertThatThrownBy(() -> service.create(details(List.of()), session))
                .isInstanceOf(InvalidOrderException.class);
        CreateOrderDetails incomplete = new CreateOrderDetails(
                tenantId,
                List.of(new RequestedItemDetails(productA, 1)),
                new DeliveryAddressDetails("", "123", "Centro", "1000", "BA"),
                null);
        assertThatThrownBy(() -> service.create(incomplete, session))
                .isInstanceOf(InvalidOrderException.class);
        verifyNoInteractions(catalogApiClient, orderRepository, outboxMessageRepository);
    }

    @Test
    void propagatesOutboxFailureSoTransactionRollsBack() {
        givenProduct(productA, "Remera", "10.00", Currency.ARS, 5);
        when(outboxMessageRepository.saveAndFlush(any(OutboxMessage.class)))
                .thenThrow(new IllegalStateException("db down"));

        assertThatThrownBy(() -> service.create(
                details(List.of(new RequestedItemDetails(productA, 1))), session))
                .isInstanceOf(IllegalStateException.class);
        verify(orderRepository).save(any(Order.class));
        verify(metrics, never()).orderCreated();
    }

    private void assertRejected(List<RequestedItemDetails> items) {
        assertThatThrownBy(() -> service.create(details(items), session))
                .isInstanceOf(InvalidOrderException.class);
        verifyNoInteractions(orderRepository, outboxMessageRepository, outboxDeliveryRepository, metrics);
    }

    private Order capturedOrder() {
        ArgumentCaptor<Order> captor = ArgumentCaptor.forClass(Order.class);
        verify(orderRepository).save(captor.capture());
        return captor.getValue();
    }

    private OutboxMessage capturedOutbox() {
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxMessageRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    @SuppressWarnings("unchecked")
    private void assertDeliveriesFor(UUID messageId) {
        ArgumentCaptor<List<OutboxDelivery>> captor = ArgumentCaptor.forClass(List.class);
        verify(outboxDeliveryRepository).saveAll(captor.capture());
        assertThat(captor.getValue())
                .hasSize(2)
                .allSatisfy(delivery -> assertThat(delivery.getId().getMessageId()).isEqualTo(messageId))
                .extracting(delivery -> delivery.getId().getBroker())
                .containsExactlyInAnyOrder(OutboxBroker.RABBIT, OutboxBroker.KAFKA);
    }

    private void givenProduct(
            UUID productId, String name, String price, Currency currency, Integer stock) {
        when(catalogApiClient.product(productId, tenantId)).thenReturn(Optional.of(
                product(productId, tenantId, name, price, currency, stock)));
    }

    private ProductDetails product(
            UUID productId,
            UUID ownerAccountId,
            String name,
            String price,
            Currency currency,
            Integer stock) {
        return new ProductDetails(
                productId, ownerAccountId, name, new BigDecimal(price), currency, stock, "ACTIVE");
    }

    private CreateOrderDetails details(List<RequestedItemDetails> items) {
        return new CreateOrderDetails(
                tenantId,
                items,
                new DeliveryAddressDetails("Calle", "123", "Centro", "1000", "Buenos Aires"),
                "Timbre azul");
    }
}
