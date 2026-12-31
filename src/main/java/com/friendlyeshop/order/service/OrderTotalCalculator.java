package com.friendlyeshop.order.service;

import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.dto.in.OrderItemDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

@Component
public class OrderTotalCalculator {

    private static final int MONEY_SCALE = 2;

    public List<CurrencyTotalResponse> totalsByCurrency(List<OrderItemDetails> items) {
        Map<Currency, BigDecimal> totals = new LinkedHashMap<>();
        items.forEach(item -> totals.merge(item.currency(), item.lineTotal(), BigDecimal::add));
        return roundedTotals(totals);
    }

    public List<CurrencyTotalResponse> totalsByCurrency(Order order) {
        Map<Currency, BigDecimal> totals = new LinkedHashMap<>();
        order.getItems().forEach(item -> totals.merge(
                item.getCurrency(), lineTotal(item), BigDecimal::add));
        return roundedTotals(totals);
    }

    public BigDecimal total(List<OrderItemDetails> items) {
        return items.stream()
                .map(OrderItemDetails::lineTotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add)
                .setScale(MONEY_SCALE, RoundingMode.HALF_UP);
    }

    private static List<CurrencyTotalResponse> roundedTotals(Map<Currency, BigDecimal> totals) {
        return totals.entrySet().stream()
                .map(entry -> CurrencyTotalResponse.from(
                        entry.getKey(), entry.getValue().setScale(MONEY_SCALE, RoundingMode.HALF_UP)))
                .toList();
    }

    private static BigDecimal lineTotal(OrderItem item) {
        return item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
    }
}
