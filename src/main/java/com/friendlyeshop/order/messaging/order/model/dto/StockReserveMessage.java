package com.friendlyeshop.order.messaging.order.model.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StockReserveMessage(
        UUID commandId, UUID orderId, Instant occurredAt, List<StockReserveItem> items) {

    public static StockReserveMessage from(
            UUID orderId, UUID commandId, Instant occurredAt, List<StockReserveItem> items) {
        return new StockReserveMessage(commandId, orderId, occurredAt, List.copyOf(items));
    }
}
