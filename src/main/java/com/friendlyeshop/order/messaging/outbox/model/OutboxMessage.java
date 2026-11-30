package com.friendlyeshop.order.messaging.outbox.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import java.util.UUID;
import lombok.Getter;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

@Entity
@Table(name = "outbox_messages")
@Getter
public class OutboxMessage {

    @Id
    @Column(name = "message_id")
    private UUID messageId;

    @Column(name = "event_type", nullable = false, length = 50)
    private String eventType;

    @Column(name = "aggregate_id", nullable = false)
    private UUID aggregateId;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "payload", nullable = false, columnDefinition = "jsonb")
    private String payload;

    @Column(name = "occurred_at", nullable = false)
    private Instant occurredAt;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected OutboxMessage() {
    }

    public static OutboxMessage create(
            UUID messageId,
            String eventType,
            UUID aggregateId,
            String payload,
            Instant occurredAt) {
        OutboxMessage message = new OutboxMessage();
        message.messageId = messageId;
        message.eventType = eventType;
        message.aggregateId = aggregateId;
        message.payload = payload;
        message.occurredAt = occurredAt;
        message.createdAt = occurredAt;
        return message;
    }
}
