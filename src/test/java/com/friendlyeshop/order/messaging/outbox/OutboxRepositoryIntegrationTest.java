package com.friendlyeshop.order.messaging.outbox;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.messaging.outbox.model.OutboxDelivery;
import com.friendlyeshop.order.messaging.outbox.model.OutboxMessage;
import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxMessageRepository;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.data.domain.PageRequest;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

@DataJpaTest(properties = "spring.jpa.hibernate.ddl-auto=validate")
@Testcontainers
class OutboxRepositoryIntegrationTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer("postgres:17");

    @Autowired
    private OutboxMessageRepository messageRepository;

    @Autowired
    private OutboxDeliveryRepository deliveryRepository;

    @Test
    void storesMessagesAndPublishesDeliveriesPerBroker() {
        UUID messageId = UUID.randomUUID();
        UUID aggregateId = UUID.randomUUID();
        Instant now = Instant.now();
        messageRepository.saveAndFlush(OutboxMessage.create(
                messageId, "order.placed", aggregateId, "{\"a\": 1}", now));
        deliveryRepository.save(OutboxDelivery.pending(messageId, OutboxBroker.RABBIT, now));
        deliveryRepository.save(OutboxDelivery.pending(messageId, OutboxBroker.KAFKA, now));

        List<PendingDelivery> pending = deliveryRepository.findReady(
                OutboxBroker.RABBIT,
                OutboxStatus.PENDING,
                now.plusSeconds(1),
                PageRequest.of(0, 10));
        assertThat(pending).hasSize(1);
        assertThat(pending.getFirst().messageId()).isEqualTo(messageId);
        assertThat(pending.getFirst().eventType()).isEqualTo("order.placed");
        assertThat(pending.getFirst().aggregateId()).isEqualTo(aggregateId);
        assertThat(pending.getFirst().payload()).isEqualTo("{\"a\": 1}");

        assertThat(deliveryRepository.markPublished(
                messageId, OutboxBroker.RABBIT, OutboxStatus.PUBLISHED, now))
                .isEqualTo(1);
        assertThat(deliveryRepository.findReady(
                OutboxBroker.RABBIT,
                OutboxStatus.PENDING,
                now.plusSeconds(1),
                PageRequest.of(0, 10)))
                .isEmpty();
        assertThat(deliveryRepository.countByIdBrokerAndStatus(
                OutboxBroker.KAFKA, OutboxStatus.PENDING))
                .isEqualTo(1);

        assertThat(deliveryRepository.recordFailure(
                messageId, OutboxBroker.KAFKA, now.plusSeconds(30)))
                .isEqualTo(1);
        assertThat(deliveryRepository.findReady(
                OutboxBroker.KAFKA,
                OutboxStatus.PENDING,
                now.plusSeconds(1),
                PageRequest.of(0, 10)))
                .isEmpty();
    }
}
