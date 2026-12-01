package com.friendlyeshop.order.messaging.kafka.publisher;

import com.friendlyeshop.order.messaging.outbox.OutboxPublishOutcome;
import com.friendlyeshop.order.messaging.outbox.OutboxPublisher;
import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class KafkaOutboxPublisher implements OutboxPublisher {

    private final KafkaTemplate<String, String> kafkaTemplate;

    private final String topic;

    private final long sendTimeoutMs;

    public KafkaOutboxPublisher(
            KafkaTemplate<String, String> kafkaTemplate,
            @Value("${app.kafka.topic:orders.events}") String topic,
            @Value("${app.kafka.send-timeout-ms:5000}") long sendTimeoutMs) {
        this.kafkaTemplate = kafkaTemplate;
        this.topic = topic;
        this.sendTimeoutMs = sendTimeoutMs;
    }

    @Override
    public OutboxPublishOutcome publish(PendingDelivery delivery) {
        try {
            kafkaTemplate
                    .send(topic, delivery.aggregateId().toString(), delivery.payload())
                    .get(sendTimeoutMs, TimeUnit.MILLISECONDS);
            return OutboxPublishOutcome.success();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return OutboxPublishOutcome.failure("interrupted while awaiting Kafka confirmation");
        } catch (ExecutionException | TimeoutException | RuntimeException exception) {
            return OutboxPublishOutcome.failure("kafka publish failed: " + exception.getMessage());
        }
    }
}
