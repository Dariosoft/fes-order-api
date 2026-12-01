package com.friendlyeshop.order.messaging.order.model.dto;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record OrderLifecycleMessage(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        UUID orderId,
        UUID tenantId,
        BigDecimal total,
        Currency currency,
        String paymentId,
        String reason) {

    public static OrderLifecycleMessage from(
            Order order, UUID eventId, OrderStatus target, PaymentEventMessage payment) {
        boolean paid = target == OrderStatus.PAID;
        return new OrderLifecycleMessage(
                eventId,
                paid ? MessagingNames.ORDER_PAID_EVENT : MessagingNames.ORDER_CANCELLED_EVENT,
                Instant.now(),
                order.getId(),
                order.getTenantId(),
                order.getTotal(),
                order.getCurrency(),
                paid ? paymentId(payment) : null,
                paid ? null : payment.reason());
    }

    private static String paymentId(PaymentEventMessage payment) {
        return payment.attemptId() == null
                ? payment.eventId().toString()
                : payment.attemptId().toString();
    }
}
