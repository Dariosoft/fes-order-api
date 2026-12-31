package com.friendlyeshop.order.messaging;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.friendlyeshop.order.constants.MessagingNames;
import java.lang.reflect.Field;
import java.util.Arrays;
import org.junit.jupiter.api.Test;

class LegacyPaymentRemovalTest {

    @Test
    void paymentConsumersAndLifecycleMessagesAreRemoved() {
        assertThatThrownBy(() -> Class.forName(
                "com.friendlyeshop.order.messaging.kafka.listener.PaymentResultListener"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThatThrownBy(() -> Class.forName(
                "com.friendlyeshop.order.service.PaymentResultService"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThatThrownBy(() -> Class.forName(
                "com.friendlyeshop.order.messaging.kafka.model.dto.PaymentEventMessage"))
                .isInstanceOf(ClassNotFoundException.class);
        assertThatThrownBy(() -> Class.forName(
                "com.friendlyeshop.order.messaging.order.model.dto.OrderLifecycleMessage"))
                .isInstanceOf(ClassNotFoundException.class);
    }

    @Test
    void paymentEventNamesAreNotPublished() {
        String fieldNames = Arrays.stream(MessagingNames.class.getDeclaredFields())
                .map(Field::getName)
                .reduce("", (left, right) -> left + " " + right);

        assertThat(fieldNames).doesNotContain("PAID").doesNotContain("CANCELLED");
        assertThat(fieldNames).doesNotContain("PAYMENTS");
    }
}
