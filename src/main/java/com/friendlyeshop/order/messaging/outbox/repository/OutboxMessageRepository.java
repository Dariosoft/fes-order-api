package com.friendlyeshop.order.messaging.outbox.repository;

import com.friendlyeshop.order.messaging.outbox.model.OutboxMessage;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OutboxMessageRepository extends JpaRepository<OutboxMessage, UUID> {
}
