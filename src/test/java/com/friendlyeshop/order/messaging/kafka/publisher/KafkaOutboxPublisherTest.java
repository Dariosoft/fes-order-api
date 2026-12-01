package com.friendlyeshop.order.messaging.kafka.publisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.messaging.outbox.OutboxPublishOutcome;
import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.kafka.support.SendResult;

class KafkaOutboxPublisherTest {

    private static final String TOPIC = "orders.events";

    private final KafkaTemplate<String, String> kafkaTemplate = mock(KafkaTemplate.class);

    private UUID aggregateId;

    private PendingDelivery pending;

    @BeforeEach
    void setUp() {
        aggregateId = UUID.randomUUID();
        pending = new PendingDelivery(
                UUID.randomUUID(),
                "order.placed",
                aggregateId,
                "{}",
                OutboxBroker.KAFKA,
                0);
    }

    @Test
    void reportsSuccessWhenKafkaConfirms() {
        KafkaOutboxPublisher publisher = publisher(1000);
        when(kafkaTemplate.send(TOPIC, aggregateId.toString(), "{}"))
                .thenReturn(CompletableFuture.completedFuture(mock(SendResult.class)));

        assertThat(publisher.publish(pending).published()).isTrue();
    }

    @Test
    void reportsFailureWhenKafkaCompletesExceptionally() {
        KafkaOutboxPublisher publisher = publisher(1000);
        CompletableFuture<SendResult<String, String>> failed = new CompletableFuture<>();
        failed.completeExceptionally(new IllegalStateException("broker down"));
        when(kafkaTemplate.send(TOPIC, aggregateId.toString(), "{}")).thenReturn(failed);

        assertThat(publisher.publish(pending).published()).isFalse();
    }

    @Test
    void reportsFailureWhenTimeoutExpires() {
        KafkaOutboxPublisher publisher = publisher(5);
        when(kafkaTemplate.send(TOPIC, aggregateId.toString(), "{}"))
                .thenReturn(new CompletableFuture<>());

        assertThat(publisher.publish(pending).published()).isFalse();
    }

    @Test
    void reportsFailureWhenKafkaTemplateThrows() {
        KafkaOutboxPublisher publisher = publisher(1000);
        when(kafkaTemplate.send(TOPIC, aggregateId.toString(), "{}"))
                .thenThrow(new IllegalStateException("unavailable"));

        assertThat(publisher.publish(pending).published()).isFalse();
    }

    @Test
    void reportsFailureWhenInterrupted() throws Exception {
        KafkaOutboxPublisher publisher = publisher(1000);
        @SuppressWarnings("unchecked")
        CompletableFuture<SendResult<String, String>> future = mock(CompletableFuture.class);
        when(future.get(anyLong(), any())).thenThrow(new InterruptedException("stop"));
        when(kafkaTemplate.send(TOPIC, aggregateId.toString(), "{}")).thenReturn(future);

        OutboxPublishOutcome outcome = publisher.publish(pending);

        assertThat(outcome.published()).isFalse();
        assertThat(Thread.interrupted()).isTrue();
    }

    private KafkaOutboxPublisher publisher(long sendTimeoutMs) {
        return new KafkaOutboxPublisher(kafkaTemplate, TOPIC, sendTimeoutMs);
    }
}
