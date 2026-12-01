package com.friendlyeshop.order.messaging.outbox;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import com.friendlyeshop.order.messaging.outbox.repository.OutboxDeliveryRepository;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.domain.Pageable;

@ExtendWith(MockitoExtension.class)
class OutboxRelayTest {

    @Mock
    private OutboxDeliveryRepository deliveryRepository;

    @Mock
    private OutboxPublisher publisher;

    @Mock
    private OutboxRelayMetrics metrics;

    private OutboxRelay relay;

    private PendingDelivery pending;

    @BeforeEach
    void setUp() {
        relay = new OutboxRelay(
                OutboxBroker.RABBIT, deliveryRepository, publisher, metrics, 50);
        pending = new PendingDelivery(
                UUID.randomUUID(),
                "order.placed",
                UUID.randomUUID(),
                "{}",
                OutboxBroker.RABBIT,
                0);
    }

    @Test
    void publishesAndMarksBrokerDelivery() {
        when(deliveryRepository.findReady(
                eq(OutboxBroker.RABBIT), eq(OutboxStatus.PENDING), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(pending));
        when(publisher.publish(pending)).thenReturn(OutboxPublishOutcome.success());
        when(deliveryRepository.markPublished(
                eq(pending.messageId()),
                eq(OutboxBroker.RABBIT),
                eq(OutboxStatus.PUBLISHED),
                any(Instant.class)))
                .thenReturn(1);

        relay.publishPending();

        verify(deliveryRepository).markPublished(
                eq(pending.messageId()),
                eq(OutboxBroker.RABBIT),
                eq(OutboxStatus.PUBLISHED),
                any(Instant.class));
        verify(metrics).published(OutboxBroker.RABBIT);
    }

    @Test
    void recordsFailureAndSchedulesRetry() {
        when(deliveryRepository.findReady(
                eq(OutboxBroker.RABBIT), eq(OutboxStatus.PENDING), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(pending));
        when(publisher.publish(pending)).thenReturn(OutboxPublishOutcome.failure("nack"));

        relay.publishPending();

        verify(deliveryRepository).recordFailure(
                eq(pending.messageId()), eq(OutboxBroker.RABBIT), any(Instant.class));
        verify(metrics).publishFailed(OutboxBroker.RABBIT);
        verify(deliveryRepository, never()).markPublished(any(), any(), any(), any());
    }

    @Test
    void doesNotCountWhenNoDeliveryWasUpdated() {
        when(deliveryRepository.findReady(
                eq(OutboxBroker.RABBIT), eq(OutboxStatus.PENDING), any(Instant.class), any(Pageable.class)))
                .thenReturn(List.of(pending));
        when(publisher.publish(pending)).thenReturn(OutboxPublishOutcome.success());
        when(deliveryRepository.markPublished(any(), any(), any(), any())).thenReturn(0);

        relay.publishPending();

        verify(metrics, never()).published(any());
    }
}
