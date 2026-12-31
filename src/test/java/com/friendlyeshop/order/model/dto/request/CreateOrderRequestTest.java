package com.friendlyeshop.order.model.dto.request;

import static org.assertj.core.api.Assertions.assertThat;

import com.friendlyeshop.order.model.dto.in.CreateOrderDetails;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class CreateOrderRequestTest {

    private final Validator validator = Validation.buildDefaultValidatorFactory().getValidator();

    @Test
    void acceptsCompleteRequestWithoutPriceOrCurrency() {
        CreateOrderRequest request = new CreateOrderRequest(
                UUID.randomUUID(),
                List.of(new OrderItemRequest(UUID.randomUUID(), 2)),
                new DeliveryAddressRequest("Calle", "123", "Centro", "1000", "Buenos Aires"),
                "Timbre azul");

        assertThat(validator.validate(request)).isEmpty();
        CreateOrderDetails details = CreateOrderDetails.from(request);
        assertThat(details.items()).hasSize(1);
        assertThat(details.deliveryAddress().street()).isEqualTo("Calle");
        assertThat(details.deliveryNotes()).isEqualTo("Timbre azul");
    }

    @Test
    void rejectsEmptyItemsIncompleteAddressAndNonPositiveQuantity() {
        CreateOrderRequest request = new CreateOrderRequest(
                UUID.randomUUID(),
                List.of(new OrderItemRequest(UUID.randomUUID(), 0)),
                new DeliveryAddressRequest("", null, "Centro", "1000", " "),
                null);

        assertThat(validator.validate(request)).isNotEmpty();
        assertThat(validator.validate(new CreateOrderRequest(
                UUID.randomUUID(),
                List.of(),
                new DeliveryAddressRequest("Calle", "1", "Centro", "1000", "BA"),
                null))).isNotEmpty();
    }

    @Test
    void editRequestRequiresAtLeastOneItem() {
        EditOrderItemsRequest empty = new EditOrderItemsRequest(List.of());
        EditOrderItemsRequest valid = new EditOrderItemsRequest(
                List.of(new OrderItemRequest(UUID.randomUUID(), 1)));

        assertThat(validator.validate(empty)).isNotEmpty();
        assertThat(validator.validate(valid)).isEmpty();
    }
}
