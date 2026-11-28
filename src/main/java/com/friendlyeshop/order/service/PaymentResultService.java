package com.friendlyeshop.order.service;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.kafka.model.PaymentEventMessage;
import com.friendlyeshop.order.messaging.order.codec.OrderLifecycleMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.model.OrderLifecycleMessage;
import com.friendlyeshop.order.messaging.order.model.StockReleaseMessage;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderOutbox;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.repository.OrderOutboxRepository;
import com.friendlyeshop.order.repository.OrderRepository;
import java.time.Instant;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PaymentResultService {

    private final OrderRepository orderRepository;

    private final OrderOutboxRepository outboxRepository;

    private final OrderLifecycleMessageCodec lifecycleCodec;

    private final StockReleaseMessageCodec stockReleaseCodec;

    private final OrderEventMetrics metrics;

    public PaymentResultService(
            OrderRepository orderRepository,
            OrderOutboxRepository outboxRepository,
            OrderLifecycleMessageCodec lifecycleCodec,
            StockReleaseMessageCodec stockReleaseCodec,
            OrderEventMetrics metrics) {
        this.orderRepository = orderRepository;
        this.outboxRepository = outboxRepository;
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
        UUID eventId = UUID.randomUUID();
        Instant now = Instant.now();
        OrderLifecycleMessage lifecycle = OrderLifecycleMessage.from(order, eventId, target, event);
        outboxRepository.save(OrderOutbox.forKafka(
                eventId, lifecycle.eventType(), order.getId(), lifecycleCodec.encode(lifecycle), now));
    }

    private void saveStockRelease(Order order) {
        UUID commandId = UUID.randomUUID();
        Instant now = Instant.now();
        StockReleaseMessage release = StockReleaseMessage.from(order, commandId, now);
        outboxRepository.save(OrderOutbox.forRabbit(
                commandId,
                MessagingNames.STOCK_RELEASE_ROUTING_KEY,
                order.getId(),
                stockReleaseCodec.encode(release),
                now));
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
