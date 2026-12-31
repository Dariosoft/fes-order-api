package com.friendlyeshop.order.model.dto.out;

import java.util.List;
import org.springframework.data.domain.Page;

public record OrderPageResponse(
        List<OrderSummaryResponse> items,
        int page,
        int size,
        long totalItems,
        int totalPages) {

    public static OrderPageResponse from(List<OrderSummaryResponse> items, Page<?> sourcePage) {
        return new OrderPageResponse(
                List.copyOf(items),
                sourcePage.getNumber() + 1,
                sourcePage.getSize(),
                sourcePage.getTotalElements(),
                sourcePage.getTotalPages());
    }
}
