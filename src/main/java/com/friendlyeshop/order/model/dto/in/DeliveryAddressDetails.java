package com.friendlyeshop.order.model.dto.in;

import com.friendlyeshop.order.model.dto.request.DeliveryAddressRequest;

public record DeliveryAddressDetails(
        String street, String number, String locality, String postalCode, String province) {

    public static DeliveryAddressDetails from(DeliveryAddressRequest request) {
        return new DeliveryAddressDetails(
                request.street(),
                request.number(),
                request.locality(),
                request.postalCode(),
                request.province());
    }
}
