package com.friendlyeshop.order.service;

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
import com.friendlyeshop.order.model.dto.in.OrderItemDetails;
import com.friendlyeshop.order.model.dto.out.OrderResponse;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class OrderService {

    private final OrderRepository orderRepository;

    private final OutboxMessageRepository outboxMessageRepository;

    private final OutboxDeliveryRepository outboxDeliveryRepository;

    private final OrderTotalCalculator totalCalculator;

    private final OrderPlacedMessageCodec messageCodec;

    private final OrderEventMetrics metrics;

    public OrderService(
            OrderRepository orderRepository,
            OutboxMessageRepository outboxMessageRepository,
            OutboxDeliveryRepository outboxDeliveryRepository,
            OrderTotalCalculator totalCalculator,
            OrderPlacedMessageCodec messageCodec,
            OrderEventMetrics metrics) {
        this.orderRepository = orderRepository;
        this.outboxMessageRepository = outboxMessageRepository;
        this.outboxDeliveryRepository = outboxDeliveryRepository;
        this.totalCalculator = totalCalculator;
        this.messageCodec = messageCodec;
        this.metrics = metrics;
    }

    @Transactional
    public OrderResponse create(CreateOrderDetails details) {
        Currency currency = requireSingleCurrency(details.items());
        requireUniqueProducts(details.items());
        BigDecimal total = totalCalculator.total(details.items());
        Instant now = Instant.now();
        Order order = Order.create(details.tenantId(), total, currency, now);
        details.items().forEach(item -> order.addItem(OrderItem.create(
                order, item.productId(), item.quantity(), item.unitPrice(), item.currency())));
        orderRepository.save(order);
        saveOrderPlacedOutbox(order, now);
        metrics.orderCreated();
        return OrderResponse.from(order);
    }

    private void saveOrderPlacedOutbox(Order order, Instant occurredAt) {
        UUID messageId = UUID.randomUUID();
        OrderPlacedMessage message = OrderPlacedMessage.from(order, messageId);
        outboxMessageRepository.saveAndFlush(OutboxMessage.create(
                messageId,
                message.eventType(),
                order.getId(),
                messageCodec.encode(message),
                occurredAt));
        outboxDeliveryRepository.saveAll(List.of(
                OutboxDelivery.pending(messageId, OutboxBroker.RABBIT, occurredAt),
                OutboxDelivery.pending(messageId, OutboxBroker.KAFKA, occurredAt)));
    }

    private static Currency requireSingleCurrency(List<OrderItemDetails> items) {
        Currency currency = items.getFirst().currency();
        boolean mixed = items.stream().anyMatch(item -> item.currency() != currency);
        if (mixed) {
            throw new InvalidOrderException("Todos los ítems del pedido deben usar la misma moneda");
        }
        return currency;
    }

    private static void requireUniqueProducts(List<OrderItemDetails> items) {
        long distinctProducts = items.stream().map(OrderItemDetails::productId).distinct().count();
        if (distinctProducts != items.size()) {
            throw new InvalidOrderException("El pedido no puede repetir el mismo producto");
        }
    }
}
