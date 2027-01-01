package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.exception.InvalidStockResultException;
import com.friendlyeshop.order.messaging.rabbit.model.dto.StockResultMessage;
import java.time.Instant;
import java.util.UUID;

public record StockResultDetails(
        UUID eventId,
        String eventType,
        UUID orderId,
        Instant reservedAt,
        String reason,
        Instant rejectedAt) {

    public static StockResultDetails from(StockResultMessage message, String eventType) {
        return new StockResultDetails(
                message.eventId(),
                eventType,
                message.orderId(),
                message.reservedAt(),
                message.reason(),
                message.rejectedAt());
    }

    public String stockResultTag() {
        if (MessagingNames.STOCK_RESERVED_EVENT.equals(eventType)) {
            return "STOCK_RESERVED";
        }
        if (MessagingNames.STOCK_REJECTED_EVENT.equals(eventType)) {
            return "STOCK_REJECTED";
        }
        throw new InvalidStockResultException(
                "Unsupported stock result event type: " + eventType);
    }
}
