package com.friendlyeshop.order.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.repository.OrderRepository;
import org.junit.jupiter.api.Test;

class OrderNumberServiceTest {

    private final OrderRepository orderRepository = mock(OrderRepository.class);

    private final OrderNumberService service = new OrderNumberService(orderRepository);

    @Test
    void delegatesNextValueToTheGlobalSequence() {
        when(orderRepository.nextOrderNumber()).thenReturn(42L, 43L);

        assertThat(service.next()).isEqualTo(42L);
        assertThat(service.next()).isEqualTo(43L);
        verify(orderRepository, times(2)).nextOrderNumber();
    }

    @Test
    void formatsNumberWithSixDigitsAndLeadingZeros() {
        assertThat(service.format(1)).isEqualTo("#000001");
        assertThat(service.format(42)).isEqualTo("#000042");
        assertThat(service.format(999999)).isEqualTo("#999999");
    }
}
