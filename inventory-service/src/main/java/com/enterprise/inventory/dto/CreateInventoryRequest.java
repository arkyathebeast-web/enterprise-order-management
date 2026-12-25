package com.enterprise.inventory.dto;

import java.util.UUID;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;

public record CreateInventoryRequest(
        @NotNull(message = "Product ID is required")
        UUID productId,

        @Min(value = 0, message = "Available quantity must not be negative")
        Integer availableQuantity,

        @Min(value = 0, message = "Reserved quantity must not be negative")
        Integer reservedQuantity) {
}
