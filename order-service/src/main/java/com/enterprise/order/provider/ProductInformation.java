package com.enterprise.order.provider;

import java.math.BigDecimal;
import java.util.UUID;

public record ProductInformation(
        UUID productId,
        String productName,
        String sku,
        BigDecimal unitPrice) {
}
