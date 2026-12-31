package com.friendlyeshop.order.model.dto.in;

import java.util.UUID;

public record StockChangeDetails(UUID productId, int quantity) {
}
