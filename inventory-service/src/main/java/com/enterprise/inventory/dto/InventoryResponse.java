package com.enterprise.inventory.dto;

import java.time.Instant;
import java.util.UUID;

public record InventoryResponse(
        UUID id,
        UUID productId,
        Integer availableQuantity,
        Integer reservedQuantity,
        Instant createdAt,
        Instant updatedAt,
        Long version) {
}
