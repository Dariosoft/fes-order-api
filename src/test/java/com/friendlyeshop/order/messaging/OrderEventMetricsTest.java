package com.friendlyeshop.order.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import io.micrometer.core.instrument.simple.SimpleMeterRegistry;
import org.junit.jupiter.api.Test;

class OrderEventMetricsTest {

    private final SimpleMeterRegistry registry = new SimpleMeterRegistry();

    private final OrderEventMetrics metrics = new OrderEventMetrics(registry);

    @Test
    void exposesOrderAndStockCounters() {
        metrics.orderCreated();
        metrics.stockResult("STOCK_RESERVED");
        metrics.stockResult("STOCK_REJECTED");
        metrics.stockResultUnknown();

        assertThat(counter("orders_created_total")).isEqualTo(1.0);
        assertThat(counter("orders_stock_results_total", "result", "STOCK_RESERVED")).isEqualTo(1.0);
        assertThat(counter("orders_stock_results_total", "result", "STOCK_REJECTED")).isEqualTo(1.0);
        assertThat(counter("orders_stock_results_ignored_total")).isEqualTo(2.0);
        assertThat(counter("orders_stock_results_unknown_total")).isEqualTo(1.0);
        assertThatThrownBy(() -> metrics.stockResult("UNKNOWN")).isInstanceOf(IllegalArgumentException.class);
    }

    private double counter(String name, String... tags) {
        return registry.get(name).tags(tags).counter().count();
    }
}
