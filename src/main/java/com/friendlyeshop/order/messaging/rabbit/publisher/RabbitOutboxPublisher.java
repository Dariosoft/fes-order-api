package com.friendlyeshop.order.messaging.rabbit.publisher;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.messaging.outbox.OutboxPublishOutcome;
import com.friendlyeshop.order.messaging.outbox.OutboxPublisher;
import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.MessageProperties;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class RabbitOutboxPublisher implements OutboxPublisher {

    private static final String CONTENT_TYPE = "application/json";

    private static final String CONTENT_ENCODING = "UTF-8";

    private final RabbitTemplate rabbitTemplate;

    private final long confirmTimeoutMs;

    public RabbitOutboxPublisher(
            RabbitTemplate rabbitTemplate,
            @Value("${app.outbox.confirm-timeout-ms:5000}") long confirmTimeoutMs) {
        this.rabbitTemplate = rabbitTemplate;
        this.confirmTimeoutMs = confirmTimeoutMs;
    }

    @Override
    public OutboxPublishOutcome publish(PendingDelivery delivery) {
        CorrelationData correlation = new CorrelationData(delivery.messageId().toString());
        try {
            rabbitTemplate.send(
                    MessagingNames.ORDERS_EXCHANGE,
                    delivery.eventType(),
                    buildMessage(delivery),
                    correlation);
        } catch (AmqpException exception) {
            return OutboxPublishOutcome.failure("broker unavailable: " + exception.getMessage());
        }
        return awaitConfirmation(correlation);
    }

    private Message buildMessage(PendingDelivery delivery) {
        MessageProperties properties = new MessageProperties();
        properties.setContentType(CONTENT_TYPE);
        properties.setContentEncoding(CONTENT_ENCODING);
        properties.setMessageId(delivery.messageId().toString());
        properties.setType(delivery.eventType());
        byte[] body = delivery.payload().getBytes(StandardCharsets.UTF_8);
        return new Message(body, properties);
    }

    private OutboxPublishOutcome awaitConfirmation(CorrelationData correlation) {
        try {
            CorrelationData.Confirm confirm = correlation.getFuture()
                    .get(confirmTimeoutMs, TimeUnit.MILLISECONDS);
            if (!confirm.isAck()) {
                return OutboxPublishOutcome.failure("nack: " + confirm.getReason());
            }
            if (correlation.getReturned() != null) {
                return OutboxPublishOutcome.failure(
                        "returned: " + correlation.getReturned().getReplyText());
            }
            return OutboxPublishOutcome.success();
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return OutboxPublishOutcome.failure("interrupted while awaiting confirmation");
        } catch (ExecutionException | TimeoutException exception) {
            return OutboxPublishOutcome.failure("confirmation failed: " + exception.getMessage());
        }
    }
}
