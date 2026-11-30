package com.friendlyeshop.order.messaging.outbox;

import com.friendlyeshop.order.messaging.outbox.model.PendingDelivery;

public interface OutboxPublisher {

    OutboxPublishOutcome publish(PendingDelivery delivery);
}
