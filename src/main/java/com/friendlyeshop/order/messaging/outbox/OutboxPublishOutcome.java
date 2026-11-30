package com.friendlyeshop.order.messaging.outbox;

public record OutboxPublishOutcome(boolean published, String reason) {

    public static OutboxPublishOutcome success() {
        return new OutboxPublishOutcome(true, null);
    }

    public static OutboxPublishOutcome failure(String reason) {
        return new OutboxPublishOutcome(false, reason);
    }
}
