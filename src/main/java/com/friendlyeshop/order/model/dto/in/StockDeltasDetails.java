package com.friendlyeshop.order.model.dto.in;

import java.util.List;

public record StockDeltasDetails(
        List<StockChangeDetails> reserves, List<StockChangeDetails> releases) {
}
