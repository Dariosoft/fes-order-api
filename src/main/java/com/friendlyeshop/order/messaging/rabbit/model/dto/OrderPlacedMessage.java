package com.friendlyeshop.order.messaging.rabbit.model.dto;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

public record OrderPlacedMessage(
        UUID eventId,
        String eventType,
        Instant occurredAt,
        UUID orderId,
        String orderNumber,
        UUID tenantId,
        List<OrderPlacedItemMessage> items,
        List<CurrencyTotalResponse> totalsByCurrency,
        BigDecimal total,
        Currency currency) {

    public static OrderPlacedMessage from(
            Order order, UUID eventId, List<CurrencyTotalResponse> totalsByCurrency) {
        List<OrderPlacedItemMessage> itemMessages = order.getItems().stream()
                .map(OrderPlacedItemMessage::from)
                .toList();
        CurrencyTotalResponse singleTotal = totalsByCurrency.size() == 1
                ? totalsByCurrency.getFirst()
                : null;
        return new OrderPlacedMessage(
                eventId,
                MessagingNames.ORDER_PLACED_EVENT,
                order.getCreatedAt(),
                order.getId(),
                order.formattedOrderNumber(),
                order.getTenantId(),
                itemMessages,
                List.copyOf(totalsByCurrency),
                singleTotal == null ? null : singleTotal.total(),
                singleTotal == null ? null : singleTotal.currency());
    }
}
