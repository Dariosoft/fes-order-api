package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemDetails(
        UUID productId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        Currency currency) {

    public BigDecimal lineTotal() {
        return unitPrice.multiply(BigDecimal.valueOf(quantity));
    }
}
