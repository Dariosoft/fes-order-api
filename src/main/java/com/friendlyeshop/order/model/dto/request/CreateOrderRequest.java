package com.friendlyeshop.order.model.dto.request;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;
import java.util.UUID;

public record CreateOrderRequest(
        @NotNull(message = "El tenant es obligatorio")
        UUID tenantId,
        @NotEmpty(message = "El pedido debe tener al menos un ítem")
        @Valid
        List<OrderItemRequest> items,
        @NotNull(message = "La dirección de entrega es obligatoria")
        @Valid
        DeliveryAddressRequest deliveryAddress,
        @Size(max = 500, message = "Las observaciones son demasiado largas")
        String deliveryNotes) {
}
