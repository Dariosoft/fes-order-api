package com.friendlyeshop.order.model.dto.out;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record OrderSummaryResponse(
        UUID orderId,
        String orderNumber,
        Instant createdAt,
        OrderStatus status,
        List<CurrencyTotalResponse> totalsByCurrency,
        int itemCount,
        String storeName,
        String buyerName) {

    public static OrderSummaryResponse from(
            Order order,
            List<CurrencyTotalResponse> totalsByCurrency,
            String storeName,
            String buyerName) {
        return new OrderSummaryResponse(
                order.getId(),
                order.formattedOrderNumber(),
                order.getCreatedAt(),
                order.getStatus(),
                List.copyOf(totalsByCurrency),
                order.getItems().size(),
                storeName,
                buyerName);
    }
}
