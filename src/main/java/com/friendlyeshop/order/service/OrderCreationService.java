package com.friendlyeshop.order.service;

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
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.in.CreateOrderDetails;
import com.friendlyeshop.order.model.dto.in.DeliveryAddressDetails;
import com.friendlyeshop.order.model.dto.in.OrderCreationDetails;
import com.friendlyeshop.order.model.dto.in.OrderItemDetails;
import com.friendlyeshop.order.model.dto.in.ProductDetails;
import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.dto.out.OrderResponse;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.repository.OrderRepository;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderCreationService {

    private final CatalogApiClient catalogApiClient;

    private final OrderNumberService orderNumberService;

    private final OrderTotalCalculator totalCalculator;

    private final OrderRepository orderRepository;

    private final OutboxMessageRepository outboxMessageRepository;

    private final OutboxDeliveryRepository outboxDeliveryRepository;

    private final OrderPlacedMessageCodec messageCodec;

    private final OrderEventMetrics metrics;

    public OrderCreationService(
            CatalogApiClient catalogApiClient,
            OrderNumberService orderNumberService,
            OrderTotalCalculator totalCalculator,
            OrderRepository orderRepository,
            OutboxMessageRepository outboxMessageRepository,
            OutboxDeliveryRepository outboxDeliveryRepository,
            OrderPlacedMessageCodec messageCodec,
            OrderEventMetrics metrics) {
        this.catalogApiClient = catalogApiClient;
        this.orderNumberService = orderNumberService;
        this.totalCalculator = totalCalculator;
        this.orderRepository = orderRepository;
        this.outboxMessageRepository = outboxMessageRepository;
        this.outboxDeliveryRepository = outboxDeliveryRepository;
        this.messageCodec = messageCodec;
        this.metrics = metrics;
    }

    @Transactional
    public OrderResponse create(CreateOrderDetails details, AuthenticatedSession session) {
        validateDetails(details);
        List<OrderItemDetails> resolvedItems = resolveItems(details);
        List<CurrencyTotalResponse> totals = totalCalculator.totalsByCurrency(resolvedItems);
        CurrencyTotalResponse singleTotal = totals.size() == 1 ? totals.getFirst() : null;
        long orderNumber = orderNumberService.next();
        Instant now = Instant.now();
        Order order = Order.create(new OrderCreationDetails(
                details.tenantId(),
                session.accountId(),
                session.name(),
                orderNumber,
                now,
                details.deliveryAddress(),
                details.deliveryNotes(),
                resolvedItems,
                singleTotal == null ? null : singleTotal.total(),
                singleTotal == null ? null : singleTotal.currency()));
        resolvedItems.forEach(item -> order.addItem(OrderItem.create(
                order, item.productId(), item.name(), item.quantity(),
                item.unitPrice(), item.currency())));
        orderRepository.save(order);
        saveOrderPlacedOutbox(order, totals, now);
        metrics.orderCreated();
        return OrderResponse.from(order, totals);
    }

    private List<OrderItemDetails> resolveItems(CreateOrderDetails details) {
        return details.items().stream()
                .map(item -> resolveItem(item, details.tenantId()))
                .toList();
    }

    private OrderItemDetails resolveItem(RequestedItemDetails item, UUID tenantId) {
        ProductDetails product = catalogApiClient.product(item.productId(), tenantId)
                .orElseThrow(() -> new InvalidOrderException("El producto no existe en el catálogo"));
        if (!tenantId.equals(product.ownerAccountId())) {
            throw new InvalidOrderException("El producto no pertenece al vendedor del pedido");
        }
        if (product.stock() != null && product.stock() < item.quantity()) {
            throw new InvalidOrderException("No hay stock suficiente para el producto");
        }
        if (product.name() == null || product.price() == null || product.currency() == null) {
            throw new InvalidOrderException("El producto no tiene datos completos en el catálogo");
        }
        return new OrderItemDetails(
                item.productId(), product.name(), item.quantity(),
                product.price(), product.currency());
    }

    private static void validateDetails(CreateOrderDetails details) {
        if (details.items() == null || details.items().isEmpty()) {
            throw new InvalidOrderException("El pedido debe tener al menos un ítem");
        }
        validateAddress(details.deliveryAddress());
        long distinctProducts = details.items().stream()
                .map(RequestedItemDetails::productId)
                .distinct()
                .count();
        if (distinctProducts != details.items().size()) {
            throw new InvalidOrderException("El pedido no puede repetir el mismo producto");
        }
        boolean invalidQuantity = details.items().stream()
                .anyMatch(item -> item.quantity() <= 0);
        if (invalidQuantity) {
            throw new InvalidOrderException("La cantidad debe ser mayor que 0");
        }
    }

    private static void validateAddress(DeliveryAddressDetails address) {
        if (address == null
                || isBlank(address.street())
                || isBlank(address.number())
                || isBlank(address.locality())
                || isBlank(address.postalCode())
                || isBlank(address.province())) {
            throw new InvalidOrderException("La dirección de entrega está incompleta");
        }
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private void saveOrderPlacedOutbox(
            Order order, List<CurrencyTotalResponse> totals, Instant occurredAt) {
        UUID messageId = UUID.randomUUID();
        OrderPlacedMessage message = OrderPlacedMessage.from(order, messageId, totals);
        outboxMessageRepository.saveAndFlush(OutboxMessage.create(
                messageId,
                MessagingNames.ORDER_PLACED_EVENT,
                order.getId(),
                messageCodec.encode(message),
                occurredAt));
        outboxDeliveryRepository.saveAll(List.of(
                OutboxDelivery.pending(messageId, OutboxBroker.RABBIT, occurredAt),
                OutboxDelivery.pending(messageId, OutboxBroker.KAFKA, occurredAt)));
    }
}
