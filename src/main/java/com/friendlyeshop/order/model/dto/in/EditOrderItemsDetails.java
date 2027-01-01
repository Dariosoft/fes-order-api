package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.model.dto.request.EditOrderItemsRequest;
import java.util.List;

public record EditOrderItemsDetails(List<RequestedItemDetails> items) {

    public static EditOrderItemsDetails from(EditOrderItemsRequest request) {
        List<RequestedItemDetails> itemDetails = request.items().stream()
                .map(RequestedItemDetails::from)
                .toList();
        return new EditOrderItemsDetails(itemDetails);
    }
}
