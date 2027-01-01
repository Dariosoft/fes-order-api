package com.friendlyeshop.order.model.dto.out;

import com.friendlyeshop.order.model.OrderTimeline;
import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.time.Instant;

public record TimelineEntryResponse(
        OrderStatus eventType, Instant occurredAt, ActorRole actorRole) {

    public static TimelineEntryResponse from(OrderTimeline entry) {
        return new TimelineEntryResponse(
                entry.getEventType(), entry.getOccurredAt(), entry.getActorRole());
    }
}
