package com.friendlyeshop.order.messaging.kafka.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.kafka.model.PaymentEventMessage;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PaymentEventMessageReaderTest {

    private final PaymentEventMessageReader reader =
            new PaymentEventMessageReader(JsonMapper.builder().build());

    private final UUID eventId = UUID.randomUUID();

    private final UUID orderId = UUID.randomUUID();

    @Test
    void readsApprovedEvent() {
        PaymentEventMessage event = reader.read(json(PaymentEventMessage.APPROVED));

        assertThat(event.eventId()).isEqualTo(eventId);
        assertThat(event.orderId()).isEqualTo(orderId);
        assertThat(event.eventType()).isEqualTo(PaymentEventMessage.APPROVED);
    }

    @Test
    void rejectsUnsupportedEventType() {
        assertThatThrownBy(() -> reader.read(json("payment.refunded")))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> reader.read("not-json"))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    private String json(String eventType) {
        return "{\"eventId\":\"" + eventId + "\","
                + "\"eventType\":\"" + eventType + "\","
                + "\"occurredAt\":\"2026-11-28T12:00:00Z\","
                + "\"orderId\":\"" + orderId + "\","
                + "\"tenantId\":\"" + UUID.randomUUID() + "\","
                + "\"attemptId\":\"" + UUID.randomUUID() + "\","
                + "\"amount\":10.00,"
                + "\"currency\":\"ARS\","
                + "\"reason\":\"DECLINED\"}";
    }
}
