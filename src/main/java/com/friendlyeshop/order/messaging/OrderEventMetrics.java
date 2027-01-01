package com.friendlyeshop.order.messaging;

import com.friendlyeshop.order.model.enums.OrderStatus;
import io.micrometer.core.instrument.Counter;
import io.micrometer.core.instrument.MeterRegistry;
import org.springframework.stereotype.Component;

@Component
public class OrderEventMetrics {

    private final MeterRegistry registry;

    private final Counter ordersCreated;

    private final Counter stockReserved;

    private final Counter stockRejected;

    private final Counter stockResultsIgnored;

    private final Counter stockResultsUnknown;

    public OrderEventMetrics(MeterRegistry registry) {
        this.registry = registry;
        this.ordersCreated = Counter.builder("orders_created_total")
                .description("Orders accepted through POST /orders/purchases")
                .register(registry);
        this.stockReserved = Counter.builder("orders_stock_results_total")
                .tag("result", "STOCK_RESERVED")
                .register(registry);
        this.stockRejected = Counter.builder("orders_stock_results_total")
                .tag("result", "STOCK_REJECTED")
                .register(registry);
        this.stockResultsIgnored = Counter.builder("orders_stock_results_ignored_total")
                .description("Stock results received that do not change order state")
                .register(registry);
        this.stockResultsUnknown = Counter.builder("orders_stock_results_unknown_total")
                .description("Stock results received for unknown orders")
                .register(registry);
    }

    public void orderCreated() {
        ordersCreated.increment();
    }

    public void transitionApplied(OrderStatus targetStatus) {
        transition(targetStatus, "applied");
    }

    public void transitionRejected(OrderStatus targetStatus) {
        transition(targetStatus, "rejected");
    }

    public void editApplied() {
        edit("applied");
    }

    public void editRejected() {
        edit("rejected");
    }

    private void transition(OrderStatus targetStatus, String result) {
        Counter.builder("orders_transitions_total")
                .tag("status", targetStatus.name())
                .tag("result", result)
                .register(registry)
                .increment();
    }

    private void edit(String result) {
        Counter.builder("orders_edits_total")
                .tag("result", result)
                .register(registry)
                .increment();
    }

    public void stockCommand(String routingKey) {
        Counter.builder("orders_stock_commands_total")
                .tag("routingKey", routingKey)
                .register(registry)
                .increment();
    }

    public void stockResult(String result) {
        switch (result) {
            case "STOCK_RESERVED" -> stockReserved.increment();
            case "STOCK_REJECTED" -> stockRejected.increment();
            default -> throw new IllegalArgumentException("Not a stock result tag: " + result);
        }
        stockResultsIgnored.increment();
    }

    public void stockResultUnknown() {
        stockResultsUnknown.increment();
    }
}
