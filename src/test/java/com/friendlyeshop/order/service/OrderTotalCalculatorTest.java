package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.model.dto.in.OrderItemDetails;
import com.friendlyeshop.order.model.dto.out.CurrencyTotalResponse;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class OrderTotalCalculatorTest {

    private final OrderTotalCalculator calculator = new OrderTotalCalculator();

    @Test
    void sumsQuantityTimesAgreedPrice() {
        List<OrderItemDetails> items = List.of(
                item("10.00", 2, Currency.ARS),
                item("5.50", 1, Currency.ARS));

        assertThat(calculator.total(items)).isEqualByComparingTo("25.50");
    }

    @Test
    void roundsHalfUpToTwoDecimals() {
        List<OrderItemDetails> items = List.of(item("10.005", 3, Currency.ARS));

        assertThat(calculator.total(items)).isEqualByComparingTo("30.02");
    }

    @Test
    void returnsZeroWhenAllItemsAreFree() {
        List<OrderItemDetails> items = List.of(item("0.00", 5, Currency.ARS));

        assertThat(calculator.total(items)).isEqualByComparingTo("0.00");
    }

    @Test
    void groupsTotalsByCurrencyWithoutBlockingMixedOrders() {
        List<OrderItemDetails> items = List.of(
                item("10.00", 2, Currency.ARS),
                item("5.00", 3, Currency.USD),
                item("2.50", 1, Currency.ARS));

        List<CurrencyTotalResponse> totals = calculator.totalsByCurrency(items);

        assertThat(totals)
                .extracting(CurrencyTotalResponse::currency)
                .containsExactly(Currency.ARS, Currency.USD);
        assertThat(totals.get(0).total()).isEqualByComparingTo("22.50");
        assertThat(totals.get(1).total()).isEqualByComparingTo("15.00");
    }

    @Test
    void roundsGroupedTotalsHalfUpToTwoDecimals() {
        List<OrderItemDetails> items = List.of(
                item("10.005", 3, Currency.ARS),
                item("1.00", 1, Currency.USD));

        List<CurrencyTotalResponse> totals = calculator.totalsByCurrency(items);

        assertThat(totals.get(0).total()).isEqualByComparingTo("30.02");
        assertThat(totals.get(1).total()).isEqualByComparingTo("1.00");
    }

    private OrderItemDetails item(String unitPrice, int quantity, Currency currency) {
        return new OrderItemDetails(
                UUID.randomUUID(), "Product", quantity, new BigDecimal(unitPrice), currency);
    }
}
