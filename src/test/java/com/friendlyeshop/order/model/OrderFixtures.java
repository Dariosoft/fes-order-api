package com.friendlyeshop.order.model;

import com.friendlyeshop.order.model.dto.in.DeliveryAddressDetails;
import com.friendlyeshop.order.model.dto.in.OrderCreationDetails;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public final class OrderFixtures {

    private static final DeliveryAddressDetails ADDRESS =
            new DeliveryAddressDetails("Calle", "123", "Centro", "1000", "Buenos Aires");

    private OrderFixtures() {
    }

    public static Order placed(UUID tenantId, Instant createdAt, long orderNumber) {
        return Order.create(new OrderCreationDetails(
                tenantId,
                UUID.randomUUID(),
                "Buyer",
                orderNumber,
                createdAt,
                ADDRESS,
                null,
                List.of(),
                null,
                null));
    }

    public static Order placed(
            UUID tenantId,
            BigDecimal total,
            Currency currency,
            Instant createdAt,
            long orderNumber) {
        return placedFor(tenantId, UUID.randomUUID(), "Buyer", total, currency, createdAt, orderNumber);
    }

    public static Order placedFor(
            UUID tenantId,
            UUID buyerAccountId,
            String buyerName,
            BigDecimal total,
            Currency currency,
            Instant createdAt,
            long orderNumber) {
        return Order.create(new OrderCreationDetails(
                tenantId,
                buyerAccountId,
                buyerName,
                orderNumber,
                createdAt,
                ADDRESS,
                "Timbre azul",
                List.of(),
                total,
                currency));
    }
}
