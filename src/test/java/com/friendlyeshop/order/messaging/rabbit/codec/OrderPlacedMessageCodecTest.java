package com.friendlyeshop.order.messaging.rabbit.codec;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.messaging.rabbit.model.dto.OrderPlacedMessage;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderFixtures;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

class OrderPlacedMessageCodecTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private final OrderPlacedMessageCodec codec = new OrderPlacedMessageCodec(jsonMapper);

    private Order order;

    private UUID productId;

    @BeforeEach
    void setUp() {
        productId = UUID.randomUUID();
        order = OrderFixtures.placed(UUID.randomUUID(),
                Instant.parse("2026-12-01T12:00:00Z"), 42L);
        order.addItem(OrderItem.create(
                order, productId, "Remera", 2, new BigDecimal("10.00"), Currency.ARS));
    }

    @Test
    void serializesSingleCurrencyOrderWithLegacyTotalsAndOrderNumber() {
        OrderPlacedMessage message = OrderPlacedMessage.from(
                order, UUID.randomUUID(),
                List.of(CurrencyTotalResponse.from(Currency.ARS, new BigDecimal("20.00"))));
        String payload = codec.encode(message);
        OrderPlacedMessage decoded = codec.decode(payload);
        JsonNode tree = jsonMapper.readTree(payload);

        assertThat(message.eventType()).isEqualTo(MessagingNames.ORDER_PLACED_EVENT);
        assertThat(decoded.eventType()).isEqualTo("order.placed");
        assertThat(decoded.orderId()).isEqualTo(order.getId());
        assertThat(decoded.tenantId()).isEqualTo(order.getTenantId());
        assertThat(decoded.orderNumber()).isEqualTo("#000042");
        assertThat(decoded.items()).hasSize(1);
        assertThat(decoded.totalsByCurrency()).hasSize(1);
        assertThat(decoded.totalsByCurrency().getFirst().currency()).isEqualTo(Currency.ARS);
        assertThat(decoded.totalsByCurrency().getFirst().total()).isEqualByComparingTo("20.00");
        assertThat(tree.get("orderNumber").asString()).isEqualTo("#000042");
        assertThat(tree.get("totalsByCurrency").get(0).get("currency").asString()).isEqualTo("ARS");
        assertThat(decoded.total()).isEqualByComparingTo("20.00");
        assertThat(decoded.currency()).isEqualTo(Currency.ARS);
    }

    @Test
    void omitsLegacyTotalsForMultiCurrencyOrder() {
        order.addItem(OrderItem.create(
                order, UUID.randomUUID(), "Gorra", 1, new BigDecimal("5.00"), Currency.USD));
        OrderPlacedMessage message = OrderPlacedMessage.from(
                order, UUID.randomUUID(),
                List.of(
                        CurrencyTotalResponse.from(Currency.ARS, new BigDecimal("20.00")),
                        CurrencyTotalResponse.from(Currency.USD, new BigDecimal("5.00"))));
        String payload = codec.encode(message);
        OrderPlacedMessage decoded = codec.decode(payload);
        JsonNode tree = jsonMapper.readTree(payload);

        assertThat(decoded.totalsByCurrency()).hasSize(2);
        assertThat(decoded.total()).isNull();
        assertThat(decoded.currency()).isNull();
        assertThat(tree.get("total").isNull() || tree.get("total").isMissingNode()).isTrue();
        assertThat(tree.get("currency").isNull() || tree.get("currency").isMissingNode()).isTrue();
    }
}
