package com.friendlyeshop.order.model.dto.in;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.friendlyeshop.order.model.enums.Currency;
import java.math.BigDecimal;
import java.util.UUID;

@JsonIgnoreProperties(ignoreUnknown = true)
public record ProductDetails(
        UUID id,
        UUID ownerAccountId,
        String name,
        BigDecimal price,
        Currency currency,
        Integer stock,
        String stage) {
}
