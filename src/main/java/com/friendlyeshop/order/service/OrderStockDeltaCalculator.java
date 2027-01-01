package com.friendlyeshop.order.service;

import com.friendlyeshop.order.model.dto.in.RequestedItemDetails;
import com.friendlyeshop.order.model.dto.in.StockChangeDetails;
import com.friendlyeshop.order.model.dto.in.StockDeltasDetails;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.stereotype.Component;

@Component
public class OrderStockDeltaCalculator {

    public StockDeltasDetails calculate(
            Map<UUID, Integer> previousQuantities, List<RequestedItemDetails> requestedItems) {
        List<StockChangeDetails> reserves = new ArrayList<>();
        List<StockChangeDetails> releases = new ArrayList<>();
        Map<UUID, Integer> requested = new LinkedHashMap<>();
        for (RequestedItemDetails item : requestedItems) {
            requested.put(item.productId(), item.quantity());
            Integer previous = previousQuantities.get(item.productId());
            int delta = previous == null ? item.quantity() : item.quantity() - previous;
            if (delta > 0) {
                reserves.add(new StockChangeDetails(item.productId(), delta));
            } else if (delta < 0) {
                releases.add(new StockChangeDetails(item.productId(), -delta));
            }
        }
        previousQuantities.forEach((productId, previousQuantity) -> {
            if (!requested.containsKey(productId)) {
                releases.add(new StockChangeDetails(productId, previousQuantity));
            }
        });
        return new StockDeltasDetails(reserves, releases);
    }
}
