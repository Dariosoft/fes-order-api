package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.constants.MessagingNames;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.model.dto.in.StockResultDetails;
import com.friendlyeshop.order.model.enums.StockResultOutcome;
import com.friendlyeshop.order.repository.OrderRepository;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class StockResultServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderEventMetrics metrics;

    private StockResultService stockResultService;

    @BeforeEach
    void setUp() {
        stockResultService = new StockResultService(orderRepository, metrics);
    }

    @Test
    void recordsReservedResultWithoutTouchingTheOrder() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.existsById(orderId)).thenReturn(true);

        StockResultOutcome outcome =
                stockResultService.apply(result(MessagingNames.STOCK_RESERVED_EVENT, orderId));

        assertThat(outcome).isEqualTo(StockResultOutcome.RECORDED);
        verify(metrics).stockResult("STOCK_RESERVED");
        verify(orderRepository, never()).save(any());
    }

    @Test
    void recordsRejectedResultWithoutTouchingTheOrder() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.existsById(orderId)).thenReturn(true);

        StockResultOutcome outcome =
                stockResultService.apply(result(MessagingNames.STOCK_REJECTED_EVENT, orderId));

        assertThat(outcome).isEqualTo(StockResultOutcome.RECORDED);
        verify(metrics).stockResult("STOCK_REJECTED");
    }

    @Test
    void confirmsRedeliveredResultIdempotently() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.existsById(orderId)).thenReturn(true);

        StockResultOutcome first =
                stockResultService.apply(result(MessagingNames.STOCK_RESERVED_EVENT, orderId));
        StockResultOutcome second =
                stockResultService.apply(result(MessagingNames.STOCK_RESERVED_EVENT, orderId));

        assertThat(first).isEqualTo(StockResultOutcome.RECORDED);
        assertThat(second).isEqualTo(StockResultOutcome.RECORDED);
        verify(metrics, org.mockito.Mockito.times(2)).stockResult("STOCK_RESERVED");
    }

    @Test
    void reportsUnknownOrderWithoutUpdatingAnything() {
        UUID orderId = UUID.randomUUID();
        when(orderRepository.existsById(orderId)).thenReturn(false);

        StockResultOutcome outcome =
                stockResultService.apply(result(MessagingNames.STOCK_RESERVED_EVENT, orderId));

        assertThat(outcome).isEqualTo(StockResultOutcome.UNKNOWN);
        verify(metrics).stockResultUnknown();
        verify(metrics, never()).stockResult(any());
    }

    private StockResultDetails result(String eventType, UUID orderId) {
        return new StockResultDetails(
                UUID.randomUUID(), eventType, orderId, Instant.now(), "reason", Instant.now());
    }
}
