package com.friendlyeshop.order.model.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import java.util.List;

public record EditOrderItemsRequest(
        @NotEmpty(message = "El pedido debe tener al menos un ítem")
        @Valid
        List<OrderItemRequest> items) {
}
