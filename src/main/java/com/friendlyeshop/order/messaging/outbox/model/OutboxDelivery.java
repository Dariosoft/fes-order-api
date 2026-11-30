package com.friendlyeshop.order.messaging.outbox.model;

import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import jakarta.persistence.Column;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;

@Entity
@Table(name = "outbox_deliveries")
@Getter
public class OutboxDelivery {

    @EmbeddedId
    private OutboxDeliveryId id;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 20)
    private OutboxStatus status;

    @Column(name = "attempts", nullable = false)
    private int attempts;

    @Column(name = "next_attempt_at", nullable = false)
    private Instant nextAttemptAt;

    @Column(name = "published_at")
    private Instant publishedAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OutboxDelivery() {
    }

    public static OutboxDelivery pending(UUID messageId, OutboxBroker broker, Instant now) {
        OutboxDelivery delivery = new OutboxDelivery();
        delivery.id = new OutboxDeliveryId(messageId, broker);
        delivery.status = OutboxStatus.PENDING;
        delivery.attempts = 0;
        delivery.nextAttemptAt = now;
        delivery.createdAt = now;
        return delivery;
    }
}
