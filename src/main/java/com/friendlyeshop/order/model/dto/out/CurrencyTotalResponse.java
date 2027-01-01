package com.friendlyeshop.order.model.dto.out;

import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;

public record CurrencyTotalResponse(Currency currency, BigDecimal total) {

    public static CurrencyTotalResponse from(Currency currency, BigDecimal total) {
        return new CurrencyTotalResponse(currency, total);
    }
}
