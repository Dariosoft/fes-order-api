package com.friendlyeshop.order.messaging.outbox;

import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import io.micrometer.core.instrument.Gauge;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class OutboxRelayMetrics {

    private final MeterRegistry registry;

    public OutboxRelayMetrics(
            MeterRegistry registry, OutboxDeliveryRepository deliveryRepository) {
        this.registry = registry;
        for (OutboxBroker broker : OutboxBroker.values()) {
            Gauge.builder(
                            "outbox_pending_count",
                            deliveryRepository,
                            repository -> repository.countByIdBrokerAndStatus(
                                    broker, OutboxStatus.PENDING))
                    .tag("broker", broker.name())
                    .description("Outbox deliveries waiting to be published")
                    .register(registry);
        }
    }

    public void published(OutboxBroker broker) {
        registry.counter("outbox_published_total", "broker", broker.name()).increment();
    }

    public void publishFailed(OutboxBroker broker) {
        registry.counter("outbox_publish_failures_total", "broker", broker.name()).increment();
    }
}
