package com.friendlyeshop.order.messaging.kafka.model.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

public record PaymentEventMessage(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        UUID orderId,
        UUID tenantId,
        UUID attemptId,
        BigDecimal amount,
        String currency,
        String reason) {

    public static final String APPROVED = "payment.approved";

    public static final String REJECTED = "payment.rejected";
}
