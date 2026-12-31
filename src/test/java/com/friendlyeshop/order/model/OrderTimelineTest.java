package com.friendlyeshop.order.model;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.model.enums.ActorRole;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderTimelineTest {

    @Test
    void recordsMilestoneOnceWithoutDuplicates() {
        Instant now = Instant.parse("2026-12-01T10:00:00Z");
        Order order = OrderFixtures.placed(UUID.randomUUID(), now, 1);

        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, now);
        order.addTimelineEntry(OrderStatus.PREPARING, ActorRole.SELLER, now.plusSeconds(5));

        assertThat(order.getTimeline()).hasSize(2);
        OrderTimeline entry = order.getTimeline().get(1);
        assertThat(entry.getEventType()).isEqualTo(OrderStatus.PREPARING);
        assertThat(entry.getActorRole()).isEqualTo(ActorRole.SELLER);
        assertThat(entry.getOccurredAt()).isEqualTo(now);
        assertThat(order.hasMilestone(OrderStatus.PLACED)).isTrue();
        assertThat(order.hasMilestone(OrderStatus.PREPARING)).isTrue();
    }
}
