package com.friendlyeshop.order.model;

import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;

@Entity
@Table(name = "order_timeline")
@Getter
public class OrderTimeline {

    @EmbeddedId
    private OrderTimelineId id;

    @MapsId("orderId")
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Enumerated(EnumType.STRING)
    @Column(name = "actor_role", nullable = false, length = 10)
    private ActorRole actorRole;

    protected OrderTimeline() {
    }

    public static OrderTimeline create(
            Order order, OrderStatus eventType, ActorRole actorRole, Instant occurredAt) {
        OrderTimeline entry = new OrderTimeline();
        entry.id = new OrderTimelineId(order.getId(), eventType);
        entry.order = order;
        entry.occurredAt = occurredAt;
        entry.actorRole = actorRole;
        return entry;
    }

    public OrderStatus getEventType() {
        return id.getEventType();
    }
}
