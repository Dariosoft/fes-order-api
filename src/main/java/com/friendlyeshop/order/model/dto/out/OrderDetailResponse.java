package com.friendlyeshop.order.model.dto.out;

import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderPermission;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;

public record OrderDetailResponse(
        ActorRole viewerRole,
        List<OrderPermission> permissions,
        String orderNumber,
        Instant createdAt,
        OrderStatus status,
        List<OrderItemResponse> items,
        List<CurrencyTotalResponse> totalsByCurrency,
        DeliveryAddressResponse deliveryAddress,
        String deliveryNotes,
        List<TimelineEntryResponse> timeline) {

    public static OrderDetailResponse from(
            Order order,
            ActorRole viewerRole,
            List<OrderPermission> permissions,
            List<CurrencyTotalResponse> totalsByCurrency) {
        List<OrderItemResponse> itemResponses = order.getItems().stream()
                .map(OrderItemResponse::from)
                .toList();
        List<TimelineEntryResponse> timeline = order.getTimeline().stream()
                .sorted(Comparator.comparingInt(entry -> entry.getEventType().ordinal()))
                .map(TimelineEntryResponse::from)
                .toList();
        return new OrderDetailResponse(
                viewerRole,
                List.copyOf(permissions),
                order.formattedOrderNumber(),
                order.getCreatedAt(),
                order.getStatus(),
                itemResponses,
                List.copyOf(totalsByCurrency),
                DeliveryAddressResponse.from(order),
                order.getDeliveryNotes(),
                timeline);
    }
}
