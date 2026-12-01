package com.friendlyeshop.order.messaging.kafka.reader;

import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.format.DateTimeParseException;
import java.util.UUID;
import org.springframework.stereotype.Component;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

@Component
public class PaymentEventMessageReader {

    private final JsonMapper jsonMapper;

    public PaymentEventMessageReader(JsonMapper jsonMapper) {
        this.jsonMapper = jsonMapper;
    }

    public PaymentEventMessage read(String payload) {
        JsonNode root = readObject(payload);
        String eventType = requiredText(root, "eventType");
        if (!PaymentEventMessage.APPROVED.equals(eventType)
                && !PaymentEventMessage.REJECTED.equals(eventType)) {
            throw new InvalidPaymentEventException("Unsupported payment event " + eventType);
        }
        return new PaymentEventMessage(
                requiredUuid(root, "eventId"),
                eventType,
                requiredInstant(root, "occurredAt"),
                requiredUuid(root, "orderId"),
                requiredUuid(root, "tenantId"),
                optionalUuid(root, "attemptId"),
                optionalDecimal(root, "amount"),
                optionalText(root, "currency"),
                optionalText(root, "reason"));
    }

    private JsonNode readObject(String payload) {
        if (payload == null || payload.isBlank()) {
            throw new InvalidPaymentEventException("Payment event payload is empty");
        }
        JsonNode root;
        try {
            root = jsonMapper.readTree(payload);
        } catch (JacksonException exception) {
            throw new InvalidPaymentEventException("Payment event is not valid JSON", exception);
        }
        if (root == null || !root.isObject()) {
            throw new InvalidPaymentEventException("Payment event must be a JSON object");
        }
        return root;
    }

    private String requiredText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull() || !node.isString() || node.asString().isBlank()) {
            throw new InvalidPaymentEventException("Payment event is missing " + field);
        }
        return node.asString().strip();
    }

    private String optionalText(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        String value = node.asString();
        return value == null || value.isBlank() ? null : value.strip();
    }

    private UUID requiredUuid(JsonNode root, String field) {
        try {
            return UUID.fromString(requiredText(root, field));
        } catch (IllegalArgumentException exception) {
            throw new InvalidPaymentEventException("Payment event has an invalid " + field, exception);
        }
    }

    private UUID optionalUuid(JsonNode root, String field) {
        String value = optionalText(root, field);
        if (value == null) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException exception) {
            throw new InvalidPaymentEventException("Payment event has an invalid " + field, exception);
        }
    }

    private BigDecimal optionalDecimal(JsonNode root, String field) {
        JsonNode node = root.get(field);
        if (node == null || node.isNull()) {
            return null;
        }
        if (!node.isNumber()) {
            throw new InvalidPaymentEventException("Payment event has an invalid " + field);
        }
        return node.decimalValue();
    }

    private Instant requiredInstant(JsonNode root, String field) {
        try {
            return Instant.parse(requiredText(root, field));
        } catch (DateTimeParseException exception) {
            throw new InvalidPaymentEventException("Payment event has an invalid " + field, exception);
        }
    }
}
