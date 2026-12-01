package com.friendlyeshop.order.messaging.outbox;

import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;

public interface OutboxPublisher {

    OutboxPublishOutcome publish(PendingDelivery delivery);
}
