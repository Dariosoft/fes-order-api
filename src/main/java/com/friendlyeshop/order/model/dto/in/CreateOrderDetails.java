package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.model.dto.request.CreateOrderRequest;
import java.util.List;
import java.util.UUID;

public record CreateOrderDetails(
        UUID tenantId,
        List<RequestedItemDetails> items,
        DeliveryAddressDetails deliveryAddress,
        String deliveryNotes) {

    public static CreateOrderDetails from(CreateOrderRequest request) {
        List<RequestedItemDetails> itemDetails = request.items().stream()
                .map(RequestedItemDetails::from)
                .toList();
        return new CreateOrderDetails(
                request.tenantId(),
                itemDetails,
                DeliveryAddressDetails.from(request.deliveryAddress()),
                request.deliveryNotes());
    }
}
