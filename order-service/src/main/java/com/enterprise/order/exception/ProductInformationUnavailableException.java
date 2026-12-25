package com.enterprise.order.exception;

public class ProductInformationUnavailableException extends RuntimeException {
    public ProductInformationUnavailableException(String message) {
        super(message);
    }
}
