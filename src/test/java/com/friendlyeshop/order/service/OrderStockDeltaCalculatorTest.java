package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.dto.in.StockChangeDetails;
import com.friendlyeshop.order.model.dto.in.StockDeltasDetails;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderStockDeltaCalculatorTest {

    private final OrderStockDeltaCalculator calculator = new OrderStockDeltaCalculator();

    @Test
    void reservesIncreasesAndNewItemsAndReleasesDecreasesAndRemovedItems() {
        UUID increased = UUID.randomUUID();
        UUID decreased = UUID.randomUUID();
        UUID removed = UUID.randomUUID();
        UUID added = UUID.randomUUID();
        UUID unchanged = UUID.randomUUID();
        Map<UUID, Integer> previous = new LinkedHashMap<>();
        previous.put(increased, 2);
        previous.put(decreased, 5);
        previous.put(removed, 3);
        previous.put(unchanged, 1);

        StockDeltasDetails deltas = calculator.calculate(previous, List.of(
                new RequestedItemDetails(increased, 4),
                new RequestedItemDetails(decreased, 2),
                new RequestedItemDetails(unchanged, 1),
                new RequestedItemDetails(added, 6)));

        assertThat(deltas.reserves()).containsExactly(
                new StockChangeDetails(increased, 2),
                new StockChangeDetails(added, 6));
        assertThat(deltas.releases()).containsExactly(
                new StockChangeDetails(decreased, 3),
                new StockChangeDetails(removed, 3));
    }

    @Test
    void emitsNoCommandsWhenQuantitiesDoNotChange() {
        UUID product = UUID.randomUUID();
        StockDeltasDetails deltas = calculator.calculate(
                Map.of(product, 2), List.of(new RequestedItemDetails(product, 2)));

        assertThat(deltas.reserves()).isEmpty();
        assertThat(deltas.releases()).isEmpty();
    }
}
