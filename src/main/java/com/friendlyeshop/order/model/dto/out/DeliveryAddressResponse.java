package com.friendlyeshop.order.model.dto.out;

import com.friendlyeshop.order.model.Order;

public record DeliveryAddressResponse(
        String street, String number, String locality, String postalCode, String province) {

    public static DeliveryAddressResponse from(Order order) {
        return new DeliveryAddressResponse(
                order.getDeliveryStreet(),
                order.getDeliveryNumber(),
                order.getDeliveryLocality(),
                order.getDeliveryPostalCode(),
                order.getDeliveryProvince());
    }
}
