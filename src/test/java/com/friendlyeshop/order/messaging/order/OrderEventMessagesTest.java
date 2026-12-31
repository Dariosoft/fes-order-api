package com.friendlyeshop.order.messaging.order;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseItem;
import com.friendlyeshop.order.messaging.order.model.dto.StockReleaseMessage;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderFixtures;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

class OrderEventMessagesTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    private final StockReleaseMessageCodec stockReleaseCodec =
            new StockReleaseMessageCodec(jsonMapper);

    private final UUID tenantId = UUID.randomUUID();

    private final UUID productId = UUID.randomUUID();

    private final Instant now = Instant.parse("2026-11-30T12:00:00Z");

    private Order order;

    @BeforeEach
    void setUp() {
        order = OrderFixtures.placed(tenantId, new BigDecimal("29800.00"), Currency.ARS, now, 1);
        order.addItem(OrderItem.create(
                order, productId, "Product", 2, new BigDecimal("14900.00"), Currency.ARS));
    }

    @Test
    void encodesStockReleaseWithItems() {
        StockReleaseMessage message = StockReleaseMessage.from(
                order.getId(),
                UUID.randomUUID(),
                now,
                List.of(new StockReleaseItem(productId, 2)));

        assertThat(stockReleaseCodec.encode(message))
                .contains(order.getId().toString())
                .contains(productId.toString())
                .contains("\"quantity\":2");
    }
}
