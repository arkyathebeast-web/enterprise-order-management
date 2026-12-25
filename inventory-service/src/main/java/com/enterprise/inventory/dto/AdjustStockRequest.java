package com.enterprise.inventory.dto;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotNull;

public record AdjustStockRequest(
        @NotNull(message = "Quantity is required")
        Integer quantity) {

    @AssertTrue(message = "Quantity must not be zero")
    public boolean isQuantityNonZero() {
        return quantity == null || quantity != 0;
    }
}
