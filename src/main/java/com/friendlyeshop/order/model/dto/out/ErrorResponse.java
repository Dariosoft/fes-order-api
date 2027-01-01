package com.friendlyeshop.order.model.dto.out;

import java.util.List;

public record ErrorResponse(String code, String message, List<String> fields) {

    public static ErrorResponse validation(List<String> fields) {
        return new ErrorResponse("validation_error", "Solicitud inválida", List.copyOf(fields));
    }

    public static ErrorResponse business(String message) {
        return new ErrorResponse("invalid_order", message, List.of());
    }

    public static ErrorResponse unauthorized() {
        return new ErrorResponse("unauthorized", "La sesión no es válida", List.of());
    }

    public static ErrorResponse forbidden() {
        return new ErrorResponse(
                "forbidden", "No tenés permiso para acceder a este pedido", List.of());
    }

    public static ErrorResponse orderNotFound() {
        return new ErrorResponse("order_not_found", "Pedido no encontrado", List.of());
    }

    public static ErrorResponse orderConflict(String message) {
        return new ErrorResponse("order_conflict", message, List.of());
    }
}
