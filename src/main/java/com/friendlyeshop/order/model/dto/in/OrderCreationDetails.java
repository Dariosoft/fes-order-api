package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderCreationDetails(
        UUID tenantId,
        UUID buyerAccountId,
        String buyerName,
        long orderNumber,
        Instant createdAt,
        DeliveryAddressDetails deliveryAddress,
        String deliveryNotes,
        List<OrderItemDetails> items,
        BigDecimal total,
        Currency currency) {
}
