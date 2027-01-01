package com.friendlyeshop.order.model.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record DeliveryAddressRequest(
        @NotBlank(message = "La calle es obligatoria")
        @Size(max = 200, message = "La calle es demasiado larga")
        String street,
        @NotBlank(message = "El número es obligatorio")
        @Size(max = 50, message = "El número es demasiado largo")
        String number,
        @NotBlank(message = "La localidad es obligatoria")
        @Size(max = 120, message = "La localidad es demasiado larga")
        String locality,
        @NotBlank(message = "El código postal es obligatorio")
        @Size(max = 20, message = "El código postal es demasiado largo")
        String postalCode,
        @NotBlank(message = "La provincia es obligatoria")
        @Size(max = 120, message = "La provincia es demasiado larga")
        String province) {
}
