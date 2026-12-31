package com.friendlyeshop.order.model.dto.out;

import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.util.UUID;

public record OrderItemResponse(
        UUID productId,
        String name,
        int quantity,
        BigDecimal unitPrice,
        Currency currency) {

    public static OrderItemResponse from(OrderItem item) {
        return new OrderItemResponse(
                item.getId().getProductId(),
                item.getName(),
                item.getQuantity(),
                item.getUnitPrice(),
                item.getCurrency());
    }
}
