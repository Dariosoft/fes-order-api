package com.friendlyeshop.order.messaging.outbox.repository;

import com.friendlyeshop.order.messaging.outbox.model.OutboxDelivery;
import com.friendlyeshop.order.messaging.outbox.model.OutboxDeliveryId;
import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.transaction.annotation.Transactional;

public interface OutboxDeliveryRepository extends JpaRepository<OutboxDelivery, OutboxDeliveryId> {

    @Query("""
            SELECT new com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery(
                m.messageId, m.eventType, m.aggregateId, m.payload, d.id.broker, d.attempts)
            FROM OutboxDelivery d, OutboxMessage m
            WHERE m.messageId = d.id.messageId
              AND d.id.broker = :broker
              AND d.status = :status
              AND d.nextAttemptAt <= :now
            ORDER BY m.occurredAt ASC, m.messageId ASC
            """)
    List<PendingDelivery> findReady(
            @Param("broker") OutboxBroker broker,
            @Param("status") OutboxStatus status,
            @Param("now") Instant now,
            Pageable pageable);

    long countByIdBrokerAndStatus(OutboxBroker broker, OutboxStatus status);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboxDelivery d SET d.status = :status, d.publishedAt = :publishedAt "
            + "WHERE d.id.messageId = :messageId AND d.id.broker = :broker")
    int markPublished(
            @Param("messageId") UUID messageId,
            @Param("broker") OutboxBroker broker,
            @Param("status") OutboxStatus status,
            @Param("publishedAt") Instant publishedAt);

    @Transactional
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("UPDATE OutboxDelivery d SET d.attempts = d.attempts + 1, d.nextAttemptAt = :nextAttemptAt "
            + "WHERE d.id.messageId = :messageId AND d.id.broker = :broker")
    int recordFailure(
            @Param("messageId") UUID messageId,
            @Param("broker") OutboxBroker broker,
            @Param("nextAttemptAt") Instant nextAttemptAt);
}
