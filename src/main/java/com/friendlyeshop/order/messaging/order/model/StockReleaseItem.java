package com.friendlyeshop.order.messaging.order.model;

import java.util.UUID;

public record StockReleaseItem(UUID productId, int quantity) {
}
