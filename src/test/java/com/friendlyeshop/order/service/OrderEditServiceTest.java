package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.mockito.ArgumentMatchers.anyString;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.client.catalog.CatalogApiClient;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReserveMessageCodec;
import com.friendlyeshop.order.messaging.outbox.model.OutboxDelivery;
import com.friendlyeshop.order.messaging.outbox.model.OutboxMessage;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxMessageRepository;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderFixtures;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.in.EditOrderItemsDetails;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import org.springframework.dao.OptimisticLockingFailureException;

class OrderEditServiceTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);

    private final CatalogApiClient catalogApiClient = mock(CatalogApiClient.class);

    private final OutboxMessageRepository outboxMessageRepository =
            mock(OutboxMessageRepository.class);

    private final OutboxDeliveryRepository outboxDeliveryRepository =
            mock(OutboxDeliveryRepository.class);

    private final OrderEventMetrics metrics = mock(OrderEventMetrics.class);

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private OrderEditService service;

    private UUID tenantId;

    private UUID buyerId;

    private UUID existingProduct;

    private UUID newProduct;

    private AuthenticatedSession sellerSession;

    private Order order;

    @BeforeEach
    void setUp() {
        service = new OrderEditService(
                orderRepository,
                catalogApiClient,
                new OrderTotalCalculator(),
                new OrderPermissionService(),
                new OrderStockDeltaCalculator(),
                outboxMessageRepository,
                outboxDeliveryRepository,
                new StockReleaseMessageCodec(jsonMapper),
                new StockReserveMessageCodec(jsonMapper),
                metrics);
        tenantId = UUID.randomUUID();
        buyerId = UUID.randomUUID();
        existingProduct = UUID.randomUUID();
        newProduct = UUID.randomUUID();
        sellerSession = new AuthenticatedSession(tenantId, "seller@example.com", "Seller");
        order = OrderFixtures.placedFor(
                tenantId,
                buyerId,
                "Buyer",
                new BigDecimal("20.00"),
                Currency.ARS,
                Instant.parse("2026-12-01T10:00:00Z"),
                1L);
        order.addItem(OrderItem.create(
                order, existingProduct, "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
        order.accept();
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, Instant.now());
        when(orderRepository.findById(order.getId())).thenReturn(Optional.of(order));
    }

    @Test
    void preservesExistingPriceAndCurrencyAndTakesCurrentCatalogValuesForNewItems() {
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera Nueva", "99.00", Currency.USD, 10)));
        when(catalogApiClient.product(newProduct, tenantId)).thenReturn(Optional.of(
                product(newProduct, "Gorra", "5.00", Currency.USD, 10)));

        OrderDetailResponse detail = service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 3),
                        new RequestedItemDetails(newProduct, 2))),
                sellerSession);

        assertThat(order.getItems()).hasSize(2);
        var existing = order.getItems().stream()
                .filter(item -> item.getId().getProductId().equals(existingProduct))
                .findFirst()
                .orElseThrow();
        assertThat(existing.getName()).isEqualTo("Remera");
        assertThat(existing.getUnitPrice()).isEqualByComparingTo("10.00");
        assertThat(existing.getCurrency()).isEqualTo(Currency.ARS);
        assertThat(existing.getQuantity()).isEqualTo(3);
        var added = order.getItems().stream()
                .filter(item -> item.getId().getProductId().equals(newProduct))
                .findFirst()
                .orElseThrow();
        assertThat(added.getName()).isEqualTo("Gorra");
        assertThat(added.getUnitPrice()).isEqualByComparingTo("5.00");
        assertThat(added.getCurrency()).isEqualTo(Currency.USD);
        assertThat(detail.viewerRole()).isEqualTo(ActorRole.SELLER);
        assertThat(detail.permissions())
                .containsExactly(OrderPermission.EDIT, OrderPermission.SHIP);
        assertThat(detail.totalsByCurrency())
                .extracting(total -> total.currency())
                .containsExactly(Currency.ARS, Currency.USD);
        assertThat(detail.totalsByCurrency().get(0).total()).isEqualByComparingTo("30.00");
        assertThat(detail.totalsByCurrency().get(1).total()).isEqualByComparingTo("10.00");
        assertThat(order.getTotal()).isNull();
        assertThat(order.getCurrency()).isNull();
        verify(orderRepository).saveAndFlush(order);
        verify(metrics).editApplied();
    }

    @Test
    void removesItemWhenMissingFromRequest() {
        when(catalogApiClient.product(newProduct, tenantId)).thenReturn(Optional.of(
                product(newProduct, "Gorra", "5.00", Currency.ARS, 10)));

        service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(new RequestedItemDetails(newProduct, 1))),
                sellerSession);

        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().getFirst().getId().getProductId()).isEqualTo(newProduct);
    }

    @Test
    void skipsStockValidationWhenStockIsNullAndAllowsReductionWithLowStock() {
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera", "10.00", Currency.ARS, null)));

        OrderDetailResponse detail = service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 5))),
                sellerSession);

        assertThat(order.getItems().getFirst().getQuantity()).isEqualTo(5);
        assertThat(detail.totalsByCurrency().getFirst().total()).isEqualByComparingTo("50.00");
    }

    @Test
    void rejectsInvalidListsDuplicatesAndQuantities() {
        assertThatThrownBy(() -> service.editItems(
                order.getId(), new EditOrderItemsDetails(List.of()), sellerSession))
                .isInstanceOf(InvalidOrderException.class);
        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 1),
                        new RequestedItemDetails(existingProduct, 2))),
                sellerSession))
                .isInstanceOf(InvalidOrderException.class);
        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 0))),
                sellerSession))
                .isInstanceOf(InvalidOrderException.class);
        verifyNoInteractions(catalogApiClient, outboxMessageRepository, outboxDeliveryRepository);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsMissingForeignAndOutOfStockProductsWithoutChanges() {
        UUID foreignProduct = UUID.randomUUID();
        OrderItem original = order.getItems().getFirst();
        when(catalogApiClient.product(foreignProduct, tenantId)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(new RequestedItemDetails(foreignProduct, 1))),
                sellerSession))
                .isInstanceOf(InvalidOrderException.class);

        when(catalogApiClient.product(newProduct, tenantId)).thenReturn(Optional.of(
                product(newProduct, "Gorra", "5.00", Currency.ARS, 1)));
        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(new RequestedItemDetails(newProduct, 2))),
                sellerSession))
                .isInstanceOf(InvalidOrderException.class);

        when(catalogApiClient.product(newProduct, tenantId)).thenReturn(Optional.of(new ProductDetails(
                newProduct, UUID.randomUUID(), "Gorra", BigDecimal.ONE, Currency.ARS, 10, "ACTIVE")));
        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(new RequestedItemDetails(newProduct, 1))),
                sellerSession))
                .isInstanceOf(InvalidOrderException.class);

        assertThat(order.getItems()).hasSize(1);
        assertThat(order.getItems().getFirst()).isSameAs(original);
        verify(orderRepository, never()).saveAndFlush(any());
    }

    @Test
    void rejectsInsufficientStockForExistingIncrement() {
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera", "10.00", Currency.ARS, 0)));

        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 3))),
                sellerSession))
                .isInstanceOf(InvalidOrderException.class);
        assertThat(order.getItems().getFirst().getQuantity()).isEqualTo(2);
    }

    @Test
    void rejectsNonSellerAndWrongState() {
        AuthenticatedSession stranger =
                new AuthenticatedSession(UUID.randomUUID(), "other@example.com", "Other");
        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 1))),
                stranger))
                .isInstanceOf(ForbiddenOrderAccessException.class);

        Order placed = OrderFixtures.placedFor(
                tenantId, buyerId, "Buyer", BigDecimal.TEN, Currency.ARS, Instant.now(), 2L);
        when(orderRepository.findById(placed.getId())).thenReturn(Optional.of(placed));
        assertThatThrownBy(() -> service.editItems(
                placed.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 1))),
                sellerSession))
                .isInstanceOf(OrderConflictException.class);
        verifyNoInteractions(catalogApiClient);
    }

    @Test
    void reportsMissingOrder() {
        UUID missing = UUID.randomUUID();
        when(orderRepository.findById(missing)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.editItems(
                missing,
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 1))),
                sellerSession))
                .isInstanceOf(OrderNotFoundException.class);
    }

    @Test
    void propagatesOptimisticLockConflict() {
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera", "10.00", Currency.ARS, 10)));
        when(orderRepository.saveAndFlush(any(Order.class)))
                .thenThrow(new OptimisticLockingFailureException("concurrent"));

        assertThatThrownBy(() -> service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 1))),
                sellerSession))
                .isInstanceOf(OptimisticLockingFailureException.class);
        verify(metrics).editRejected();
        verifyNoInteractions(outboxMessageRepository, outboxDeliveryRepository);
    }

    @Test
    void emitsStockReserveCommandForIncrementAndNewItem() {
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera", "10.00", Currency.ARS, 10)));
        when(catalogApiClient.product(newProduct, tenantId)).thenReturn(Optional.of(
                product(newProduct, "Gorra", "5.00", Currency.ARS, 10)));

        service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 4),
                        new RequestedItemDetails(newProduct, 2))),
                sellerSession);

        OutboxMessage outbox = capturedOutbox();
        assertThat(outbox.getEventType()).isEqualTo(MessagingNames.STOCK_RESERVE_ROUTING_KEY);
        assertThat(outbox.getAggregateId()).isEqualTo(order.getId());
        JsonNode payload = jsonMapper.readTree(outbox.getPayload());
        assertThat(payload.get("commandId").asString()).isEqualTo(outbox.getMessageId().toString());
        assertThat(payload.get("orderId").asString()).isEqualTo(order.getId().toString());
        assertThat(payload.get("occurredAt").asString()).isNotBlank();
        assertThat(payload.get("items")).hasSize(2);
        assertStockItem(payload.get("items").get(0), existingProduct, 2);
        assertStockItem(payload.get("items").get(1), newProduct, 2);

        ArgumentCaptor<OutboxDelivery> deliveryCaptor =
                ArgumentCaptor.forClass(OutboxDelivery.class);
        verify(outboxDeliveryRepository).save(deliveryCaptor.capture());
        assertThat(deliveryCaptor.getValue().getId().getMessageId())
                .isEqualTo(outbox.getMessageId());
        assertThat(deliveryCaptor.getValue().getId().getBroker()).isEqualTo(OutboxBroker.RABBIT);
        verify(metrics).stockCommand(MessagingNames.STOCK_RESERVE_ROUTING_KEY);
    }

    @Test
    void emitsStockReleaseCommandForDecreaseAndRemovedItem() {
        UUID removedProduct = UUID.randomUUID();
        order.addItem(OrderItem.create(
                order, removedProduct, "Pantalon", 5, new BigDecimal("20.00"), Currency.ARS));
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera", "10.00", Currency.ARS, 10)));

        service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 1))),
                sellerSession);

        OutboxMessage outbox = capturedOutbox();
        assertThat(outbox.getEventType()).isEqualTo(MessagingNames.STOCK_RELEASE_ROUTING_KEY);
        JsonNode payload = jsonMapper.readTree(outbox.getPayload());
        assertThat(payload.get("commandId").asString()).isEqualTo(outbox.getMessageId().toString());
        assertThat(payload.get("items")).hasSize(2);
        assertStockItem(payload.get("items").get(0), existingProduct, 1);
        assertStockItem(payload.get("items").get(1), removedProduct, 5);
        verify(metrics).stockCommand(MessagingNames.STOCK_RELEASE_ROUTING_KEY);
    }

    @Test
    void emitsNoCommandsWhenQuantitiesDoNotChange() {
        when(catalogApiClient.product(existingProduct, tenantId)).thenReturn(Optional.of(
                product(existingProduct, "Remera", "10.00", Currency.ARS, 10)));

        service.editItems(
                order.getId(),
                new EditOrderItemsDetails(List.of(
                        new RequestedItemDetails(existingProduct, 2))),
                sellerSession);

        verifyNoInteractions(outboxMessageRepository, outboxDeliveryRepository);
        verify(metrics, never()).stockCommand(anyString());
    }

    private OutboxMessage capturedOutbox() {
        ArgumentCaptor<OutboxMessage> captor = ArgumentCaptor.forClass(OutboxMessage.class);
        verify(outboxMessageRepository).saveAndFlush(captor.capture());
        return captor.getValue();
    }

    private static void assertStockItem(JsonNode item, UUID productId, int quantity) {
        assertThat(item.get("productId").asString()).isEqualTo(productId.toString());
        assertThat(item.get("quantity").asInt()).isEqualTo(quantity);
    }

    private ProductDetails product(
            UUID productId, String name, String price, Currency currency, Integer stock) {
        return new ProductDetails(
                productId, tenantId, name, new BigDecimal(price), currency, stock, "ACTIVE");
    }
}
