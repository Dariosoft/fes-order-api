package com.friendlyeshop.order.messaging.outbox;

import com.friendlyeshop.order.messaging.kafka.publisher.KafkaOutboxPublisher;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.messaging.rabbit.publisher.RabbitOutboxPublisher;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

@Configuration
@EnableScheduling
public class OutboxRelayConfig {

    @Bean
    public OutboxRelay rabbitOutboxRelay(
            OutboxDeliveryRepository deliveryRepository,
            RabbitOutboxPublisher publisher,
            OutboxRelayMetrics metrics,
            @Value("${app.outbox.batch-size:50}") int batchSize) {
        return new OutboxRelay(OutboxBroker.RABBIT, deliveryRepository, publisher, metrics, batchSize);
    }

    @Bean
    public OutboxRelay kafkaOutboxRelay(
            OutboxDeliveryRepository deliveryRepository,
            KafkaOutboxPublisher publisher,
            OutboxRelayMetrics metrics,
            @Value("${app.outbox.batch-size:50}") int batchSize) {
        return new OutboxRelay(OutboxBroker.KAFKA, deliveryRepository, publisher, metrics, batchSize);
    }
}
