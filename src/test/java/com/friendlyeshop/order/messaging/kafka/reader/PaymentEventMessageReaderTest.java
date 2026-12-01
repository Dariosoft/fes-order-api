package com.friendlyeshop.order.messaging.kafka.reader;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class PaymentEventMessageReaderTest {

    private final PaymentEventMessageReader reader =
            new PaymentEventMessageReader(JsonMapper.builder().build());

    private final UUID eventId = UUID.randomUUID();

    private final UUID orderId = UUID.randomUUID();

    private final UUID tenantId = UUID.randomUUID();

    private final UUID attemptId = UUID.randomUUID();

    @Test
    void readsApprovedEvent() {
        PaymentEventMessage event = reader.read(json(PaymentEventMessage.APPROVED));

        assertThat(event.eventId()).isEqualTo(eventId);
        assertThat(event.orderId()).isEqualTo(orderId);
        assertThat(event.eventType()).isEqualTo(PaymentEventMessage.APPROVED);
        assertThat(event.attemptId()).isNull();
        assertThat(event.amount()).isNull();
        assertThat(event.currency()).isNull();
        assertThat(event.reason()).isNull();
    }

    @Test
    void readsFullRejectedEvent() {
        PaymentEventMessage event = reader.read(jsonWithOptionals(PaymentEventMessage.REJECTED));

        assertThat(event.eventType()).isEqualTo(PaymentEventMessage.REJECTED);
        assertThat(event.attemptId()).isNotNull();
        assertThat(event.amount()).isEqualByComparingTo("10.00");
        assertThat(event.currency()).isEqualTo("ARS");
        assertThat(event.reason()).isEqualTo("DECLINED");
    }

    @Test
    void treatsBlankOptionalFieldsAsNull() {
        String payload = "{"
                + "\"eventId\":\"" + eventId + "\","
                + "\"eventType\":\"" + PaymentEventMessage.APPROVED + "\","
                + "\"occurredAt\":\"2026-11-28T12:00:00Z\","
                + "\"orderId\":\"" + orderId + "\","
                + "\"tenantId\":\"" + tenantId + "\","
                + "\"currency\":\"  \",\"reason\":\"  \"}";

        PaymentEventMessage event = reader.read(payload);

        assertThat(event.currency()).isNull();
        assertThat(event.reason()).isNull();
    }

    @Test
    void rejectsUnsupportedEventType() {
        assertThatThrownBy(() -> reader.read(json("payment.refunded")))
                .isInstanceOf(InvalidPaymentEventException.class)
                .hasMessageContaining("Unsupported");
    }

    @Test
    void rejectsMalformedJson() {
        assertThatThrownBy(() -> reader.read("not-json"))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    @Test
    void rejectsNullPayload() {
        assertThatThrownBy(() -> reader.read(null))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    @Test
    void rejectsBlankPayload() {
        assertThatThrownBy(() -> reader.read("   "))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    @Test
    void rejectsNonObjectPayload() {
        assertThatThrownBy(() -> reader.read("[]"))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    @Test
    void rejectsMissingOrderId() {
        String payload = json(PaymentEventMessage.APPROVED)
                .replace("\"orderId\":\"" + orderId + "\",", "");

        assertThatThrownBy(() -> reader.read(payload))
                .isInstanceOf(InvalidPaymentEventException.class)
                .hasMessageContaining("orderId");
    }

    @Test
    void rejectsInvalidEventId() {
        String payload = json(PaymentEventMessage.APPROVED).replace(eventId.toString(), "bad");

        assertThatThrownBy(() -> reader.read(payload))
                .isInstanceOf(InvalidPaymentEventException.class)
                .hasMessageContaining("eventId");
    }

    @Test
    void rejectsInvalidOccurredAt() {
        String payload = json(PaymentEventMessage.APPROVED)
                .replace("2026-11-28T12:00:00Z", "yesterday");

        assertThatThrownBy(() -> reader.read(payload))
                .isInstanceOf(InvalidPaymentEventException.class)
                .hasMessageContaining("occurredAt");
    }

    @Test
    void rejectsInvalidAttemptId() {
        String payload = jsonWithOptionals(PaymentEventMessage.APPROVED)
                .replace(attemptId.toString(), "bad");

        assertThatThrownBy(() -> reader.read(payload))
                .isInstanceOf(InvalidPaymentEventException.class)
                .hasMessageContaining("attemptId");
    }

    @Test
    void rejectsNonNumericAmount() {
        String payload = jsonWithOptionals(PaymentEventMessage.APPROVED)
                .replace("\"amount\":10.00", "\"amount\":\"ten\"");

        assertThatThrownBy(() -> reader.read(payload))
                .isInstanceOf(InvalidPaymentEventException.class)
                .hasMessageContaining("amount");
    }

    private String json(String eventType) {
        return "{"
                + "\"eventId\":\"" + eventId + "\","
                + "\"eventType\":\"" + eventType + "\","
                + "\"occurredAt\":\"2026-11-28T12:00:00Z\","
                + "\"orderId\":\"" + orderId + "\","
                + "\"tenantId\":\"" + tenantId + "\""
                + "}";
    }

    private String jsonWithOptionals(String eventType) {
        return "{"
                + "\"eventId\":\"" + eventId + "\","
                + "\"eventType\":\"" + eventType + "\","
                + "\"occurredAt\":\"2026-11-28T12:00:00Z\","
                + "\"orderId\":\"" + orderId + "\","
                + "\"tenantId\":\"" + tenantId + "\","
                + "\"attemptId\":\"" + attemptId + "\","
                + "\"amount\":10.00,"
                + "\"currency\":\"ARS\","
                + "\"reason\":\"DECLINED\""
                + "}";
    }
}
