package com.enterprise.notification.dto;

import java.util.UUID;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public record CreateNotificationRequest(
        @NotNull(message = "Order ID is required")
        UUID orderId,

        @NotBlank(message = "Recipient email is required")
        @Email(message = "Recipient must be a valid email address")
        @Size(max = 254, message = "Recipient email must not exceed 254 characters")
        String recipient,

        @NotBlank(message = "Subject is required")
        @Size(max = 200, message = "Subject must not exceed 200 characters")
        String subject,

        @NotBlank(message = "Message is required")
        @Size(max = 5000, message = "Message must not exceed 5000 characters")
        String message) {
}
