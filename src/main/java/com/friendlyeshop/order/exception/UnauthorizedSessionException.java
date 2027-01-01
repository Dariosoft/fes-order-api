package com.friendlyeshop.order.exception;

public class UnauthorizedSessionException extends RuntimeException {

    public UnauthorizedSessionException(String message) {
        super(message);
    }

    public UnauthorizedSessionException(String message, Throwable cause) {
        super(message, cause);
    }
}
