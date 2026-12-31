package com.friendlyeshop.order.messaging.order.model.dto;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StockReleaseMessage(
        UUID commandId, UUID orderId, Instant occurredAt, List<StockReleaseItem> items) {

    public static StockReleaseMessage from(
            UUID orderId, UUID commandId, Instant occurredAt, List<StockReleaseItem> items) {
        return new StockReleaseMessage(commandId, orderId, occurredAt, List.copyOf(items));
    }
}
