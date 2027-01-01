package com.friendlyeshop.order.service;

import com.friendlyeshop.order.auth.session.AuthenticatedSession;
import com.friendlyeshop.order.client.catalog.CatalogApiClient;
import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.exception.ForbiddenOrderAccessException;
import com.friendlyeshop.order.exception.InvalidOrderException;
import com.friendlyeshop.order.exception.OrderConflictException;
import com.friendlyeshop.order.exception.OrderNotFoundException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReserveMessageCodec;
import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseItem;
import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseMessage;
import com.friendlyeshop.order.messaging.order.model.dto.StockReserveItem;
import com.friendlyeshop.order.messaging.order.model.dto.StockReserveMessage;
import com.friendlyeshop.order.messaging.outbox.model.OutboxDelivery;
import com.friendlyeshop.order.messaging.outbox.model.OutboxMessage;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxMessageRepository;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.in.EditOrderItemsDetails;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.dto.in.StockChangeDetails;
import com.friendlyeshop.order.model.dto.in.StockDeltasDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.OrderDetailResponse;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.repository.OrderRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderEditService {

    private static final Logger LOG = LoggerFactory.getLogger(OrderEditService.class);

    private final OrderRepository orderRepository;

    private final CatalogApiClient catalogApiClient;

    private final OrderTotalCalculator totalCalculator;

    private final OrderPermissionService permissionService;

    private final OrderStockDeltaCalculator deltaCalculator;

    private final OutboxMessageRepository outboxMessageRepository;

    private final OutboxDeliveryRepository outboxDeliveryRepository;

    private final StockReleaseMessageCodec stockReleaseCodec;

    private final StockReserveMessageCodec stockReserveCodec;

    private final OrderEventMetrics metrics;

    public OrderEditService(
            OrderRepository orderRepository,
            CatalogApiClient catalogApiClient,
            OrderTotalCalculator totalCalculator,
            OrderPermissionService permissionService,
            OrderStockDeltaCalculator deltaCalculator,
            OutboxMessageRepository outboxMessageRepository,
            OutboxDeliveryRepository outboxDeliveryRepository,
            StockReleaseMessageCodec stockReleaseCodec,
            StockReserveMessageCodec stockReserveCodec,
            OrderEventMetrics metrics) {
        this.orderRepository = orderRepository;
        this.catalogApiClient = catalogApiClient;
        this.totalCalculator = totalCalculator;
        this.permissionService = permissionService;
        this.deltaCalculator = deltaCalculator;
        this.outboxMessageRepository = outboxMessageRepository;
        this.outboxDeliveryRepository = outboxDeliveryRepository;
        this.stockReleaseCodec = stockReleaseCodec;
        this.stockReserveCodec = stockReserveCodec;
        this.metrics = metrics;
    }

    @Transactional
    public OrderDetailResponse editItems(
            UUID orderId, EditOrderItemsDetails details, AuthenticatedSession session) {
        Order order = orderRepository.findById(orderId)
                .orElseThrow(() -> new OrderNotFoundException("Pedido no encontrado"));
        try {
            validateAccess(order, session);
            validateDetails(details);
            Map<UUID, OrderItem> currentItems = currentItems(order);
            Map<UUID, Integer> previousQuantities = previousQuantities(currentItems);
            List<OrderItem> updatedItems = resolveUpdatedItems(order, details, currentItems);
            StockDeltasDetails deltas = deltaCalculator.calculate(previousQuantities, details.items());
            order.replaceItems(updatedItems);
            List<CurrencyTotalResponse> totals = totalCalculator.totalsByCurrency(order);
            updateLegacyTotals(order, totals);
            orderRepository.saveAndFlush(order);
            saveStockCommands(order, deltas, Instant.now());
            metrics.editApplied();
            LOG.info(
                    "Edited order items orderId={} orderNumber={} status={}",
                    order.getId(), order.formattedOrderNumber(), order.getStatus());
            return OrderDetailResponse.from(
                    order,
                    ActorRole.SELLER,
                    permissionService.permissions(ActorRole.SELLER, order.getStatus()),
                    totals);
        } catch (ForbiddenOrderAccessException | InvalidOrderException | OrderConflictException
                | OptimisticLockingFailureException exception) {
            metrics.editRejected();
            LOG.warn(
                    "Rejected order edit orderId={} reason={}", orderId, exception.getMessage());
            throw exception;
        }
    }

    private static void validateAccess(Order order, AuthenticatedSession session) {
        if (!order.getTenantId().equals(session.accountId())) {
            throw new ForbiddenOrderAccessException(
                    "No tenés permiso para editar este pedido");
        }
        if (order.getStatus() != OrderStatus.PREPARING) {
            throw new OrderConflictException(
                    "La edición solo está permitida en estado PREPARING");
        }
    }

    private static void validateDetails(EditOrderItemsDetails details) {
        if (details.items() == null || details.items().isEmpty()) {
            throw new InvalidOrderException("El pedido debe tener al menos un ítem");
        }
        long distinctProducts = details.items().stream()
                .map(RequestedItemDetails::productId)
                .distinct()
                .count();
        if (distinctProducts != details.items().size()) {
            throw new InvalidOrderException("El pedido no puede repetir el mismo producto");
        }
        if (details.items().stream().anyMatch(item -> item.quantity() <= 0)) {
            throw new InvalidOrderException("La cantidad debe ser mayor que 0");
        }
    }

    private static Map<UUID, OrderItem> currentItems(Order order) {
        Map<UUID, OrderItem> currentItems = new LinkedHashMap<>();
        order.getItems().forEach(item -> currentItems.put(item.getId().getProductId(), item));
        return currentItems;
    }

    private static Map<UUID, Integer> previousQuantities(Map<UUID, OrderItem> currentItems) {
        Map<UUID, Integer> quantities = new LinkedHashMap<>();
        currentItems.forEach((productId, item) -> quantities.put(productId, item.getQuantity()));
        return quantities;
    }

    private List<OrderItem> resolveUpdatedItems(
            Order order, EditOrderItemsDetails details, Map<UUID, OrderItem> currentItems) {
        List<OrderItem> updatedItems = new ArrayList<>();
        for (RequestedItemDetails requested : details.items()) {
            ProductDetails product = catalogApiClient.product(requested.productId(), order.getTenantId())
                    .orElseThrow(() -> new InvalidOrderException(
                            "El producto no existe en el catálogo"));
            if (!order.getTenantId().equals(product.ownerAccountId())) {
                throw new InvalidOrderException(
                        "El producto no pertenece al vendedor del pedido");
            }
            OrderItem existing = currentItems.get(requested.productId());
            if (existing != null) {
                int delta = requested.quantity() - existing.getQuantity();
                if (delta > 0) {
                    requireStock(product, delta);
                }
                existing.changeQuantity(requested.quantity());
                updatedItems.add(existing);
            } else {
                requireStock(product, requested.quantity());
                if (product.name() == null || product.price() == null || product.currency() == null) {
                    throw new InvalidOrderException(
                            "El producto no tiene datos completos en el catálogo");
                }
                updatedItems.add(OrderItem.create(
                        order,
                        requested.productId(),
                        product.name(),
                        requested.quantity(),
                        product.price(),
                        product.currency()));
            }
        }
        return updatedItems;
    }

    private static void requireStock(ProductDetails product, int requiredQuantity) {
        if (product.stock() != null && product.stock() < requiredQuantity) {
            throw new InvalidOrderException("No hay stock suficiente para el producto");
        }
    }

    private void saveStockCommands(Order order, StockDeltasDetails deltas, Instant occurredAt) {
        if (!deltas.releases().isEmpty()) {
            UUID commandId = UUID.randomUUID();
            List<StockReleaseItem> items = deltas.releases().stream()
                    .map(OrderEditService::toReleaseItem)
                    .toList();
            StockReleaseMessage message = StockReleaseMessage.from(
                    order.getId(), commandId, occurredAt, items);
            saveRabbitOutbox(
                    commandId,
                    MessagingNames.STOCK_RELEASE_ROUTING_KEY,
                    order.getId(),
                    stockReleaseCodec.encode(message),
                    occurredAt);
            metrics.stockCommand(MessagingNames.STOCK_RELEASE_ROUTING_KEY);
        }
        if (!deltas.reserves().isEmpty()) {
            UUID commandId = UUID.randomUUID();
            List<StockReserveItem> items = deltas.reserves().stream()
                    .map(OrderEditService::toReserveItem)
                    .toList();
            StockReserveMessage message = StockReserveMessage.from(
                    order.getId(), commandId, occurredAt, items);
            saveRabbitOutbox(
                    commandId,
                    MessagingNames.STOCK_RESERVE_ROUTING_KEY,
                    order.getId(),
                    stockReserveCodec.encode(message),
                    occurredAt);
            metrics.stockCommand(MessagingNames.STOCK_RESERVE_ROUTING_KEY);
        }
    }

    private void saveRabbitOutbox(
            UUID messageId, String eventType, UUID aggregateId, String payload, Instant occurredAt) {
        outboxMessageRepository.saveAndFlush(OutboxMessage.create(
                messageId, eventType, aggregateId, payload, occurredAt));
        outboxDeliveryRepository.save(
                OutboxDelivery.pending(messageId, OutboxBroker.RABBIT, occurredAt));
    }

    private static StockReleaseItem toReleaseItem(StockChangeDetails change) {
        return new StockReleaseItem(change.productId(), change.quantity());
    }

    private static StockReserveItem toReserveItem(StockChangeDetails change) {
        return new StockReserveItem(change.productId(), change.quantity());
    }

    private void updateLegacyTotals(Order order, List<CurrencyTotalResponse> totals) {
        CurrencyTotalResponse singleTotal = totals.size() == 1 ? totals.getFirst() : null;
        order.updateLegacyTotals(
                singleTotal == null ? null : singleTotal.total(),
                singleTotal == null ? null : singleTotal.currency());
    }
}
