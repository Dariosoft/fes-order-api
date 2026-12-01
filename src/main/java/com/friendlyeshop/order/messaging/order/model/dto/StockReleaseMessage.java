package com.friendlyeshop.order.messaging.order.model.dto;

import com.friendlyeshop.order.model.Order;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record StockReleaseMessage(
        UUID commandId, UUID orderId, Instant occurredAt, List<StockReleaseItem> items) {

    public static StockReleaseMessage from(Order order, UUID commandId, Instant occurredAt) {
        List<StockReleaseItem> items = order.getItems().stream()
                .map(item -> new StockReleaseItem(item.getId().getProductId(), item.getQuantity()))
                .toList();
        return new StockReleaseMessage(commandId, order.getId(), occurredAt, items);
    }
}
