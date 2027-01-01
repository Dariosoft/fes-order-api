package com.friendlyeshop.order.exception;

public class ForbiddenOrderAccessException extends RuntimeException {

    public ForbiddenOrderAccessException(String message) {
        super(message);
    }
}
