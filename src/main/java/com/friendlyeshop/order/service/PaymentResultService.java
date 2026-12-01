package com.friendlyeshop.order.service;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import com.friendlyeshop.order.messaging.order.codec.OrderLifecycleMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.model.dto.OrderLifecycleMessage;
import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseMessage;
import com.friendlyeshop.order.messaging.outbox.model.OutboxDelivery;
import com.friendlyeshop.order.messaging.outbox.model.OutboxMessage;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxMessageRepository;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.PaymentResultOutcome;
import com.friendlyeshop.order.repository.OrderRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentResultService {

    private final OrderRepository orderRepository;

    private final OutboxMessageRepository outboxMessageRepository;

    private final OutboxDeliveryRepository outboxDeliveryRepository;

    private final OrderLifecycleMessageCodec lifecycleCodec;

    private final StockReleaseMessageCodec stockReleaseCodec;

    private final OrderEventMetrics metrics;

    public PaymentResultService(
            OrderRepository orderRepository,
            OutboxMessageRepository outboxMessageRepository,
            OutboxDeliveryRepository outboxDeliveryRepository,
            OrderLifecycleMessageCodec lifecycleCodec,
            StockReleaseMessageCodec stockReleaseCodec,
            OrderEventMetrics metrics) {
        this.orderRepository = orderRepository;
        this.outboxMessageRepository = outboxMessageRepository;
        this.outboxDeliveryRepository = outboxDeliveryRepository;
        this.lifecycleCodec = lifecycleCodec;
        this.stockReleaseCodec = stockReleaseCodec;
        this.metrics = metrics;
    }

    @Transactional
    public PaymentResultOutcome apply(PaymentEventMessage event) {
        OrderStatus target = targetStatus(event.eventType());
        int updated = orderRepository.transitionStatus(
                event.orderId(), OrderStatus.STOCK_RESERVED, target);
        if (updated > 0) {
            Order order = orderRepository.findById(event.orderId())
                    .orElseThrow(() -> new IllegalStateException(
                            "Order disappeared after payment transition"));
            saveLifecycle(event, order, target);
            if (target == OrderStatus.CANCELLED) {
                saveStockRelease(order);
            }
            metrics.paymentResult(target);
            return PaymentResultOutcome.APPLIED;
        }
        if (!orderRepository.existsById(event.orderId())) {
            metrics.paymentResultUnknown();
            return PaymentResultOutcome.UNKNOWN;
        }
        metrics.paymentResultIgnored();
        return PaymentResultOutcome.IGNORED;
    }

    private void saveLifecycle(PaymentEventMessage event, Order order, OrderStatus target) {
        UUID messageId = UUID.randomUUID();
        Instant now = Instant.now();
        OrderLifecycleMessage lifecycle = OrderLifecycleMessage.from(order, messageId, target, event);
        outboxMessageRepository.saveAndFlush(OutboxMessage.create(
                messageId,
                lifecycle.eventType(),
                order.getId(),
                lifecycleCodec.encode(lifecycle),
                now));
        outboxDeliveryRepository.save(OutboxDelivery.pending(
                messageId, OutboxBroker.KAFKA, now));
    }

    private void saveStockRelease(Order order) {
        UUID messageId = UUID.randomUUID();
        Instant now = Instant.now();
        StockReleaseMessage release = StockReleaseMessage.from(order, messageId, now);
        outboxMessageRepository.saveAndFlush(OutboxMessage.create(
                messageId,
                MessagingNames.STOCK_RELEASE_ROUTING_KEY,
                order.getId(),
                stockReleaseCodec.encode(release),
                now));
        outboxDeliveryRepository.save(OutboxDelivery.pending(
                messageId, OutboxBroker.RABBIT, now));
    }

    private static OrderStatus targetStatus(String eventType) {
        if (PaymentEventMessage.APPROVED.equals(eventType)) {
            return OrderStatus.PAID;
        }
        if (PaymentEventMessage.REJECTED.equals(eventType)) {
            return OrderStatus.CANCELLED;
        }
        throw new InvalidPaymentEventException("Unsupported payment event " + eventType);
    }
}
