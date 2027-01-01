package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.model.dto.request.OrderItemRequest;
import java.util.UUID;

public record RequestedItemDetails(UUID productId, int quantity) {

    public static RequestedItemDetails from(OrderItemRequest request) {
        return new RequestedItemDetails(request.productId(), request.quantity());
    }
}
