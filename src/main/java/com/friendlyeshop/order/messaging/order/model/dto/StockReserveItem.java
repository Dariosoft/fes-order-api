package com.friendlyeshop.order.messaging.order.model.dto;

import java.util.UUID;

public record StockReserveItem(UUID productId, int quantity) {
}
