package com.enterprise.notification.service;

import java.util.UUID;

import com.enterprise.notification.dto.CreateNotificationRequest;
import com.enterprise.notification.dto.NotificationResponse;
import com.enterprise.notification.entity.Notification;
import com.enterprise.notification.entity.NotificationStatus;
import com.enterprise.notification.exception.InvalidNotificationException;
import com.enterprise.notification.exception.NotificationNotFoundException;
import com.enterprise.notification.provider.EmailProvider;
import com.enterprise.notification.provider.EmailProviderResult;
import com.enterprise.notification.repository.NotificationRepository;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class NotificationService {

    private final NotificationRepository notificationRepository;
    private final EmailProvider emailProvider;

    public NotificationService(NotificationRepository notificationRepository, EmailProvider emailProvider) {
        this.notificationRepository = notificationRepository;
        this.emailProvider = emailProvider;
    }

    @Transactional
    public NotificationResponse createNotification(CreateNotificationRequest request) {
        if (request == null) {
            throw new InvalidNotificationException("Notification request is required");
        }
        if (request.orderId() == null) {
            throw new InvalidNotificationException("Order ID is required");
        }

        Notification notification;
        try {
            notification = new Notification(request.orderId(), request.recipient(), request.subject(), request.message());
        } catch (IllegalArgumentException exception) {
            throw new InvalidNotificationException(exception.getMessage());
        }

        Notification persisted = notificationRepository.saveAndFlush(notification);

        EmailProviderResult result;
        try {
            result = emailProvider.send(persisted.getOrderId(), persisted.getRecipient(),
                    persisted.getSubject(), persisted.getMessage());
        } catch (RuntimeException exception) {
            result = new EmailProviderResult(false, null, "Email provider processing failed");
        }

        if (result == null) {
            result = new EmailProviderResult(false, null, "Email provider returned no result");
        }

        persisted.complete(result.successful() ? NotificationStatus.SENT : NotificationStatus.FAILED,
                result.providerReference(), result.failureReason());

        return toResponse(notificationRepository.saveAndFlush(persisted));
    }

    @Transactional(readOnly = true)
    public NotificationResponse getNotificationById(UUID notificationId) {
        return notificationRepository.findById(notificationId)
                .map(this::toResponse)
                .orElseThrow(() -> new NotificationNotFoundException("Notification not found"));
    }

    @Transactional(readOnly = true)
    public Page<NotificationResponse> getNotificationsByOrderId(UUID orderId, Pageable pageable) {
        return notificationRepository.findByOrderId(orderId, pageable).map(this::toResponse);
    }

    private NotificationResponse toResponse(Notification notification) {
        return new NotificationResponse(notification.getId(), notification.getOrderId(), notification.getRecipient(),
                notification.getSubject(), notification.getMessage(), notification.getStatus(),
                notification.getProviderReference(), notification.getFailureReason(), notification.getCreatedAt(),
                notification.getUpdatedAt(), notification.getVersion());
    }
}