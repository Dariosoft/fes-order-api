package com.friendlyeshop.order.messaging.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import com.friendlyeshop.order.messaging.order.codec.OrderLifecycleMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.model.dto.OrderLifecycleMessage;
import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseMessage;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.OrderStatus;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OrderEventMessagesTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private final OrderLifecycleMessageCodec lifecycleCodec =
            new OrderLifecycleMessageCodec(jsonMapper);

    private final StockReleaseMessageCodec stockReleaseCodec =
            new StockReleaseMessageCodec(jsonMapper);

    private final UUID tenantId = UUID.randomUUID();

    private final UUID productId = UUID.randomUUID();

    private final Instant now = Instant.parse("2026-11-30T12:00:00Z");

    private Order order;

    @BeforeEach
    void setUp() {
        order = Order.create(tenantId, new BigDecimal("29800.00"), Currency.ARS, now);
        order.addItem(OrderItem.create(
                order, productId, 2, new BigDecimal("14900.00"), Currency.ARS));
    }

    @Test
    void encodesPaidLifecycleWithPaymentReference() {
        UUID paymentId = UUID.randomUUID();
        PaymentEventMessage payment = payment(PaymentEventMessage.APPROVED, null, paymentId);

        OrderLifecycleMessage message = OrderLifecycleMessage.from(
                order, UUID.randomUUID(), OrderStatus.PAID, payment);

        assertThat(lifecycleCodec.encode(message))
                .contains("order.paid")
                .contains(order.getId().toString())
                .contains(paymentId.toString());
    }

    @Test
    void encodesCancelledLifecycleWithReason() {
        PaymentEventMessage payment = payment(PaymentEventMessage.REJECTED, "DECLINED", null);

        OrderLifecycleMessage message = OrderLifecycleMessage.from(
                order, UUID.randomUUID(), OrderStatus.CANCELLED, payment);

        assertThat(lifecycleCodec.encode(message))
                .contains("order.cancelled")
                .contains("DECLINED");
    }

    @Test
    void paidLifecycleFallsBackToPaymentEventId() {
        UUID paymentEventId = UUID.randomUUID();
        PaymentEventMessage payment = new PaymentEventMessage(
                paymentEventId,
                PaymentEventMessage.APPROVED,
                now,
                order.getId(),
                tenantId,
                null,
                BigDecimal.TEN,
                "ARS",
                null);

        OrderLifecycleMessage message = OrderLifecycleMessage.from(
                order, UUID.randomUUID(), OrderStatus.PAID, payment);

        assertThat(lifecycleCodec.encode(message)).contains(paymentEventId.toString());
    }

    @Test
    void encodesStockReleaseWithItems() {
        StockReleaseMessage message = StockReleaseMessage.from(order, UUID.randomUUID(), now);

        assertThat(stockReleaseCodec.encode(message))
                .contains(order.getId().toString())
                .contains(productId.toString())
                .contains("\"quantity\":2");
    }

    private PaymentEventMessage payment(String type, String reason, UUID attemptId) {
        return new PaymentEventMessage(
                UUID.randomUUID(),
                type,
                now,
                order.getId(),
                tenantId,
                attemptId,
                new BigDecimal("29800.00"),
                "ARS",
                reason);
    }
}
