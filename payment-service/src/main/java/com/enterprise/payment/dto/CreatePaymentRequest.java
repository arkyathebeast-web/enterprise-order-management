package com.enterprise.payment.dto;

import java.math.BigDecimal;
import java.util.UUID;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotNull;

public record CreatePaymentRequest(
        @NotNull(message = "Order ID is required")
        UUID orderId,

        @NotNull(message = "Payment amount is required")
        @DecimalMin(value = "0.00", inclusive = false, message = "Payment amount must be greater than zero")
        @Digits(integer = 17, fraction = 2, message = "Payment amount must fit NUMERIC(19,2)")
        BigDecimal amount) {
}
