package com.friendlyeshop.order.messaging.kafka.listener;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import com.friendlyeshop.order.messaging.kafka.reader.PaymentEventMessageReader;
import com.friendlyeshop.order.service.PaymentResultService;
import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PaymentResultListenerTest {

    @Mock
    private PaymentEventMessageReader reader;

    @Mock
    private PaymentResultService paymentResultService;

    private PaymentResultListener listener;

    @BeforeEach
    void setUp() {
        listener = new PaymentResultListener(reader, paymentResultService);
    }

    @Test
    void appliesValidPaymentEvent() {
        PaymentEventMessage event = new PaymentEventMessage(
                UUID.randomUUID(),
                PaymentEventMessage.APPROVED,
                Instant.now(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                UUID.randomUUID(),
                BigDecimal.TEN,
                "ARS",
                null);
        when(reader.read("{}")).thenReturn(event);

        listener.onPaymentEvent("{}");

        verify(paymentResultService).apply(event);
    }

    @Test
    void discardsInvalidPaymentEvent() {
        when(reader.read("{}")).thenThrow(new InvalidPaymentEventException("bad"));

        listener.onPaymentEvent("{}");

        verify(paymentResultService, never()).apply(any());
    }
}
