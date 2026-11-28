package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.OrderEventMetrics;
import com.friendlyeshop.order.messaging.kafka.model.PaymentEventMessage;
import com.friendlyeshop.order.messaging.order.codec.OrderLifecycleMessageCodec;
import com.friendlyeshop.order.messaging.order.codec.StockReleaseMessageCodec;
import com.friendlyeshop.order.model.Order;
import com.friendlyeshop.order.model.OrderItem;
import com.friendlyeshop.order.model.OrderItemId;
import com.friendlyeshop.order.model.OrderOutbox;
import com.friendlyeshop.order.model.enums.Currency;
import com.friendlyeshop.order.model.enums.KafkaOutboxStatus;
import com.friendlyeshop.order.model.enums.OrderStatus;
import com.friendlyeshop.order.model.enums.OutboxStatus;
import com.friendlyeshop.order.repository.OrderOutboxRepository;
import com.friendlyeshop.order.repository.OrderRepository;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

class PaymentResultServiceTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);

    private final OrderOutboxRepository outboxRepository = mock(OrderOutboxRepository.class);

    private final OrderLifecycleMessageCodec lifecycleCodec = mock(OrderLifecycleMessageCodec.class);

    private final StockReleaseMessageCodec stockReleaseCodec = mock(StockReleaseMessageCodec.class);

    private final OrderEventMetrics metrics = mock(OrderEventMetrics.class);

    private final PaymentResultService service = new PaymentResultService(
            orderRepository, outboxRepository, lifecycleCodec, stockReleaseCodec, metrics);

    private UUID orderId;

    private PaymentEventMessage approved;

    private PaymentEventMessage rejected;

    @BeforeEach
    void setUp() {
        orderId = UUID.randomUUID();
        approved = event(PaymentEventMessage.APPROVED, null);
        rejected = event(PaymentEventMessage.REJECTED, "DECLINED");
        lenient().when(lifecycleCodec.encode(any())).thenReturn("{}");
        lenient().when(stockReleaseCodec.encode(any())).thenReturn("{}");
    }

    @Test
    void approvedPaymentMarksOrderPaidAndQueuesLifecycleEvent() {
        when(orderRepository.transitionStatus(orderId, OrderStatus.STOCK_RESERVED, OrderStatus.PAID))
                .thenReturn(1);
        Order order = order();
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        PaymentResultOutcome outcome = service.apply(approved);

        assertThat(outcome).isEqualTo(PaymentResultOutcome.APPLIED);
        ArgumentCaptor<OrderOutbox> captor = ArgumentCaptor.forClass(OrderOutbox.class);
        verify(outboxRepository).save(captor.capture());
        OrderOutbox saved = captor.getValue();
        assertThat(saved.getEventType()).isEqualTo("order.paid");
        assertThat(saved.getStatus()).isEqualTo(OutboxStatus.PUBLISHED);
        assertThat(saved.getKafkaStatus()).isEqualTo(KafkaOutboxStatus.PENDING);
        verify(metrics).paymentResult(OrderStatus.PAID);
    }

    @Test
    void rejectedPaymentCancelsOrderAndQueuesLifecycleAndRelease() {
        when(orderRepository.transitionStatus(orderId, OrderStatus.STOCK_RESERVED, OrderStatus.CANCELLED))
                .thenReturn(1);
        Order order = order();
        when(orderRepository.findById(orderId)).thenReturn(Optional.of(order));

        PaymentResultOutcome outcome = service.apply(rejected);

        assertThat(outcome).isEqualTo(PaymentResultOutcome.APPLIED);
        ArgumentCaptor<OrderOutbox> captor = ArgumentCaptor.forClass(OrderOutbox.class);
        verify(outboxRepository, times(2)).save(captor.capture());
        List<OrderOutbox> saved = captor.getAllValues();
        OrderOutbox lifecycle = saved.stream()
                .filter(row -> "order.cancelled".equals(row.getEventType()))
                .findFirst()
                .orElseThrow();
        OrderOutbox release = saved.stream()
                .filter(row -> "stock.release".equals(row.getEventType()))
                .findFirst()
                .orElseThrow();
        assertThat(lifecycle.getKafkaStatus()).isEqualTo(KafkaOutboxStatus.PENDING);
        assertThat(release.getStatus()).isEqualTo(OutboxStatus.PENDING);
        assertThat(release.getKafkaStatus()).isEqualTo(KafkaOutboxStatus.PUBLISHED);
        verify(metrics).paymentResult(OrderStatus.CANCELLED);
    }

    @Test
    void ignoresPaymentForOrderThatAlreadyLeftStockReserved() {
        when(orderRepository.transitionStatus(orderId, OrderStatus.STOCK_RESERVED, OrderStatus.PAID))
                .thenReturn(0);
        when(orderRepository.existsById(orderId)).thenReturn(true);

        PaymentResultOutcome outcome = service.apply(approved);

        assertThat(outcome).isEqualTo(PaymentResultOutcome.IGNORED);
        verify(outboxRepository, never()).save(any());
        verify(metrics).paymentResultIgnored();
    }

    @Test
    void reportsUnknownOrder() {
        when(orderRepository.transitionStatus(orderId, OrderStatus.STOCK_RESERVED, OrderStatus.PAID))
                .thenReturn(0);
        when(orderRepository.existsById(orderId)).thenReturn(false);

        PaymentResultOutcome outcome = service.apply(approved);

        assertThat(outcome).isEqualTo(PaymentResultOutcome.UNKNOWN);
        verify(metrics).paymentResultUnknown();
    }

    @Test
    void rejectsUnsupportedEventType() {
        PaymentEventMessage unsupported = new PaymentEventMessage(
                UUID.randomUUID(),
                "payment.refunded",
                Instant.now(),
                orderId,
                UUID.randomUUID(),
                null,
                BigDecimal.TEN,
                "ARS",
                null);

        assertThatThrownBy(() -> service.apply(unsupported))
                .isInstanceOf(InvalidPaymentEventException.class);
    }

    private PaymentEventMessage event(String type, String reason) {
        return new PaymentEventMessage(
                UUID.randomUUID(),
                type,
                Instant.now(),
                orderId,
                UUID.randomUUID(),
                UUID.randomUUID(),
                BigDecimal.TEN,
                "ARS",
                reason);
    }

    private Order order() {
        OrderItemId itemId = mock(OrderItemId.class);
        when(itemId.getProductId()).thenReturn(UUID.randomUUID());
        OrderItem item = mock(OrderItem.class);
        when(item.getId()).thenReturn(itemId);
        when(item.getQuantity()).thenReturn(1);
        Order order = mock(Order.class);
        when(order.getId()).thenReturn(orderId);
        when(order.getTenantId()).thenReturn(UUID.randomUUID());
        when(order.getTotal()).thenReturn(BigDecimal.TEN);
        when(order.getCurrency()).thenReturn(Currency.ARS);
        when(order.getItems()).thenReturn(List.of(item));
        return order;
    }
}
