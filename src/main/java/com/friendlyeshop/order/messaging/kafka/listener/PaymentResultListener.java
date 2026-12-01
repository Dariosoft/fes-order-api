package com.friendlyeshop.order.messaging.kafka.listener;

import com.friendlyeshop.order.exception.InvalidPaymentEventException;
import com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage;
import com.friendlyeshop.order.messaging.kafka.reader.PaymentEventMessageReader;
import com.friendlyeshop.order.service.PaymentResultService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

@Component
public class PaymentResultListener {

    private static final Logger LOG = LoggerFactory.getLogger(PaymentResultListener.class);

    private final PaymentEventMessageReader reader;

    private final PaymentResultService paymentResultService;

    public PaymentResultListener(
            PaymentEventMessageReader reader, PaymentResultService paymentResultService) {
        this.reader = reader;
        this.paymentResultService = paymentResultService;
    }

    @KafkaListener(topics = "${app.kafka.payments-topic:payments.events}", groupId = "orders.payment-results")
    public void onPaymentEvent(String payload) {
        PaymentEventMessage event;
        try {
            event = reader.read(payload);
        } catch (InvalidPaymentEventException exception) {
            LOG.warn("Discarding invalid payment event: {}", exception.getMessage());
            return;
        }
        paymentResultService.apply(event);
        LOG.info(
                "Applied payment event eventType={} orderId={}", event.eventType(), event.orderId());
    }
}
