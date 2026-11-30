package com.friendlyeshop.order.messaging.outbox;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class OutboxRelayMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private final OutboxDeliveryRepository deliveryRepository =
            mock(OutboxDeliveryRepository.class);

    @Test
    void exposesPendingGaugesAndPublishCounters() {
        when(deliveryRepository.countByIdBrokerAndStatus(OutboxBroker.RABBIT, OutboxStatus.PENDING))
                .thenReturn(2L);
        when(deliveryRepository.countByIdBrokerAndStatus(OutboxBroker.KAFKA, OutboxStatus.PENDING))
                .thenReturn(3L);
        OutboxRelayMetrics metrics = new OutboxRelayMetrics(registry, deliveryRepository);

        metrics.published(OutboxBroker.RABBIT);
        metrics.publishFailed(OutboxBroker.KAFKA);

        assertThat(registry.get("outbox_pending_count").tag("broker", "RABBIT").gauge().value())
                .isEqualTo(2.0);
        assertThat(registry.get("outbox_pending_count").tag("broker", "KAFKA").gauge().value())
                .isEqualTo(3.0);
        assertThat(registry.get("outbox_published_total").tag("broker", "RABBIT").counter().count())
                .isEqualTo(1.0);
        assertThat(registry.get("outbox_publish_failures_total").tag("broker", "KAFKA").counter().count())
                .isEqualTo(1.0);
    }
}
