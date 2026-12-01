package com.friendlyeshop.order.messaging.outbox;

import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import java.time.Instant;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;

public class OutboxRelay {

    private static final Logger LOG = LoggerFactory.getLogger(OutboxRelay.class);

    private final OutboxBroker broker;

    private final OutboxDeliveryRepository deliveryRepository;

    private final OutboxPublisher publisher;

    private final OutboxRelayMetrics metrics;

    private final int batchSize;

    public OutboxRelay(
            OutboxBroker broker,
            OutboxDeliveryRepository deliveryRepository,
            OutboxPublisher publisher,
            OutboxRelayMetrics metrics,
            int batchSize) {
        this.broker = broker;
        this.deliveryRepository = deliveryRepository;
        this.publisher = publisher;
        this.metrics = metrics;
        this.batchSize = batchSize;
    }

    @Scheduled(fixedDelayString = "${app.outbox.poll-interval-ms:5000}")
    public void publishPending() {
        List<PendingDelivery> deliveries = deliveryRepository.findReady(
                broker, OutboxStatus.PENDING, Instant.now(), PageRequest.of(0, batchSize));
        deliveries.forEach(this::publish);
    }

    private void publish(PendingDelivery delivery) {
        OutboxPublishOutcome outcome = publisher.publish(delivery);
        if (outcome.published()) {
            markPublished(delivery);
        } else {
            recordFailure(delivery, outcome.reason());
        }
    }

    private void markPublished(PendingDelivery delivery) {
        int updated = deliveryRepository.markPublished(
                delivery.messageId(), broker, OutboxStatus.PUBLISHED, Instant.now());
        if (updated > 0) {
            metrics.published(broker);
            LOG.info(
                    "Published outbox message messageId={} broker={} eventType={}",
                    delivery.messageId(), broker, delivery.eventType());
        }
    }

    private void recordFailure(PendingDelivery delivery, String reason) {
        int attempts = delivery.attempts() + 1;
        Instant nextAttemptAt = Instant.now().plus(OutboxBackoff.delayFor(attempts));
        deliveryRepository.recordFailure(delivery.messageId(), broker, nextAttemptAt);
        metrics.publishFailed(broker);
        LOG.warn(
                "Could not publish outbox message messageId={} broker={} eventType={} attempts={} reason={}",
                delivery.messageId(), broker, delivery.eventType(), attempts, reason);
    }
}
