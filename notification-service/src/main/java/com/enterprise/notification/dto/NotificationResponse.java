package com.enterprise.notification.dto;

import java.time.Instant;
import java.util.UUID;

import com.enterprise.notification.entity.NotificationStatus;

public record NotificationResponse(
        UUID id,
        UUID orderId,
        String recipient,
        String subject,
        String message,
        NotificationStatus status,
        String providerReference,
        String failureReason,
        Instant createdAt,
        Instant updatedAt,
        Long version) {
}
