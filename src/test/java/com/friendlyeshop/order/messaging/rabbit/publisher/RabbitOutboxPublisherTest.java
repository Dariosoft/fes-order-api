package com.friendlyeshop.order.messaging.rabbit.publisher;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doNothing;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.messaging.outbox.OutboxPublishOutcome;
import com.friendlyeshop.order.messaging.outbox.model.dto.PendingDelivery;
import com.friendlyeshop.order.model.enums.OutboxBroker;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.amqp.AmqpException;
import org.springframework.amqp.core.Message;
import org.springframework.amqp.core.ReturnedMessage;
import org.springframework.amqp.rabbit.connection.CorrelationData;
import org.springframework.amqp.rabbit.core.RabbitTemplate;

class RabbitOutboxPublisherTest {

    private final RabbitTemplate rabbitTemplate = mock(RabbitTemplate.class);

    private RabbitOutboxPublisher publisher;

    private PendingDelivery pending;

    @BeforeEach
    void setUp() {
        publisher = new RabbitOutboxPublisher(rabbitTemplate, 1000);
        pending = new PendingDelivery(
                UUID.randomUUID(),
                MessagingNames.ORDER_PLACED_EVENT,
                UUID.randomUUID(),
                "{\"orderId\":\"x\"}",
                OutboxBroker.RABBIT,
                0);
    }

    @Test
    void publishesRawPayloadToOrdersExchange() {
        completeSend(new CorrelationData.Confirm(true, null), null);

        OutboxPublishOutcome outcome = publisher.publish(pending);

        assertThat(outcome.published()).isTrue();
        ArgumentCaptor<Message> messageCaptor = ArgumentCaptor.forClass(Message.class);
        verify(rabbitTemplate).send(
                eq(MessagingNames.ORDERS_EXCHANGE),
                eq(MessagingNames.ORDER_PLACED_EVENT),
                messageCaptor.capture(),
                any(CorrelationData.class));
        Message sent = messageCaptor.getValue();
        assertThat(sent.getMessageProperties().getMessageId())
                .isEqualTo(pending.messageId().toString());
        assertThat(sent.getMessageProperties().getType()).isEqualTo(pending.eventType());
        assertThat(sent.getMessageProperties().getContentType()).isEqualTo("application/json");
        assertThat(new String(sent.getBody(), StandardCharsets.UTF_8)).isEqualTo(pending.payload());
    }

    @Test
    void reportsFailureWhenBrokerNacks() {
        completeSend(new CorrelationData.Confirm(false, "nack"), null);

        OutboxPublishOutcome outcome = publisher.publish(pending);

        assertThat(outcome.published()).isFalse();
        assertThat(outcome.reason()).contains("nack");
    }

    @Test
    void reportsFailureWhenMessageIsReturned() {
        ReturnedMessage returned =
                new ReturnedMessage(new Message(new byte[0]), 312, "NO_ROUTE", "orders", "order.placed");
        completeSend(new CorrelationData.Confirm(true, null), returned);

        OutboxPublishOutcome outcome = publisher.publish(pending);

        assertThat(outcome.published()).isFalse();
        assertThat(outcome.reason()).contains("returned");
    }

    @Test
    void reportsFailureWhenBrokerThrows() {
        doThrow(new AmqpException("down")).when(rabbitTemplate).send(
                anyString(), anyString(), any(Message.class), any(CorrelationData.class));

        OutboxPublishOutcome outcome = publisher.publish(pending);

        assertThat(outcome.published()).isFalse();
        assertThat(outcome.reason()).contains("broker unavailable");
    }

    @Test
    void reportsFailureWhenConfirmationTimesOut() {
        doNothing().when(rabbitTemplate).send(
                anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        RabbitOutboxPublisher shortTimeout = new RabbitOutboxPublisher(rabbitTemplate, 5);

        OutboxPublishOutcome outcome = shortTimeout.publish(pending);

        assertThat(outcome.published()).isFalse();
        assertThat(outcome.reason()).contains("confirmation failed");
    }

    @Test
    void reportsFailureWhenInterrupted() {
        doNothing().when(rabbitTemplate).send(
                anyString(), anyString(), any(Message.class), any(CorrelationData.class));
        Thread.currentThread().interrupt();
        try {
            OutboxPublishOutcome outcome = publisher.publish(pending);

            assertThat(outcome.published()).isFalse();
            assertThat(outcome.reason()).contains("interrupted");
        } finally {
            assertThat(Thread.interrupted()).isTrue();
        }
    }

    @Test
    void publishesStockCommandsToOrdersExchangeWithTheirRoutingKey() {
        PendingDelivery reserve = new PendingDelivery(
                UUID.randomUUID(),
                MessagingNames.STOCK_RESERVE_ROUTING_KEY,
                UUID.randomUUID(),
                "{\"items\":[]}",
                OutboxBroker.RABBIT,
                0);
        PendingDelivery release = new PendingDelivery(
                UUID.randomUUID(),
                MessagingNames.STOCK_RELEASE_ROUTING_KEY,
                UUID.randomUUID(),
                "{\"items\":[]}",
                OutboxBroker.RABBIT,
                0);
        completeSend(new CorrelationData.Confirm(true, null), null);

        assertThat(publisher.publish(reserve).published()).isTrue();
        assertThat(publisher.publish(release).published()).isTrue();

        verify(rabbitTemplate).send(
                eq(MessagingNames.ORDERS_EXCHANGE),
                eq(MessagingNames.STOCK_RESERVE_ROUTING_KEY),
                any(Message.class),
                any(CorrelationData.class));
        verify(rabbitTemplate).send(
                eq(MessagingNames.ORDERS_EXCHANGE),
                eq(MessagingNames.STOCK_RELEASE_ROUTING_KEY),
                any(Message.class),
                any(CorrelationData.class));
    }

    private void completeSend(CorrelationData.Confirm confirm, ReturnedMessage returned) {
        doAnswer(invocation -> {
            CorrelationData correlation = invocation.getArgument(3);
            if (returned != null) {
                correlation.setReturned(returned);
            }
            correlation.getFuture().complete(confirm);
            return null;
        }).when(rabbitTemplate).send(
                anyString(), anyString(), any(Message.class), any(CorrelationData.class));
    }
}
