package com.enterprise.inventory.exception;

public class DuplicateProductInventoryException extends RuntimeException {
    public DuplicateProductInventoryException(String message) {
        super(message);
    }
}
