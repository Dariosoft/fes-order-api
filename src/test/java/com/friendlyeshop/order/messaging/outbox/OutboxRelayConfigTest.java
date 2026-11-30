package com.friendlyeshop.order.messaging.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.friendlyeshop.order.messaging.kafka.publisher.KafkaOutboxPublisher;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.rabbit.publisher.RabbitOutboxPublisher;
import org.junit.jupiter.api.Test;

class OutboxRelayConfigTest {

    private final OutboxRelayConfig config = new OutboxRelayConfig();

    private final OutboxDeliveryRepository deliveryRepository =
            mock(OutboxDeliveryRepository.class);

    private final OutboxRelayMetrics metrics = mock(OutboxRelayMetrics.class);

    @Test
    void createsOneRelayPerBroker() {
        OutboxRelay rabbit = config.rabbitOutboxRelay(
                deliveryRepository, mock(RabbitOutboxPublisher.class), metrics, 50);
        OutboxRelay kafka = config.kafkaOutboxRelay(
                deliveryRepository, mock(KafkaOutboxPublisher.class), metrics, 50);

        assertThat(rabbit).isNotNull();
        assertThat(kafka).isNotNull();
    }
}
