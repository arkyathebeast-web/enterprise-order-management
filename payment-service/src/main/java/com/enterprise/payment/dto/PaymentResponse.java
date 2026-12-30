package com.enterprise.payment.dto;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.enterprise.payment.entity.PaymentStatus;

public record PaymentResponse(
        UUID id,
        UUID orderId,
        BigDecimal amount,
        PaymentStatus status,
        String providerReference,
        String failureReason,
        Instant createdAt,
        Instant updatedAt,
        Long version) {
}
