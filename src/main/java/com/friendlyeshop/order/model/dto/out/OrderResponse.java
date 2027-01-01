package com.friendlyeshop.order.model.dto.out;

import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.util.List;
import java.util.UUID;

public record OrderResponse(
        UUID orderId,
        String orderNumber,
        OrderStatus status,
        List<CurrencyTotalResponse> totalsByCurrency) {

    public static OrderResponse from(Order order, List<CurrencyTotalResponse> totalsByCurrency) {
        return new OrderResponse(
                order.getId(),
                order.formattedOrderNumber(),
                order.getStatus(),
                List.copyOf(totalsByCurrency));
    }
}
