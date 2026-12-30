package com.enterprise.notification.service;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import com.enterprise.notification.dto.CreateNotificationRequest;
import com.enterprise.notification.dto.NotificationResponse;
import com.enterprise.notification.entity.Notification;
import com.enterprise.notification.entity.NotificationStatus;
import com.enterprise.notification.exception.InvalidNotificationException;
import com.enterprise.notification.exception.NotificationNotFoundException;
import com.enterprise.notification.provider.EmailProvider;
import com.enterprise.notification.provider.EmailProviderResult;
import com.enterprise.notification.repository.NotificationRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class NotificationServiceTest {

    @Mock private NotificationRepository notificationRepository;
    @Mock private EmailProvider emailProvider;
    @InjectMocks private NotificationService notificationService;

    @Test
    void successfullyProcessesAndPersistsNotification() {
        UUID orderId = UUID.randomUUID();
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(emailProvider.send(orderId, "customer@example.com", "Order update", "Your order was received"))
                .thenReturn(new EmailProviderResult(true, "MOCK-EMAIL-123", null));

        NotificationResponse response = notificationService.createNotification(
                new CreateNotificationRequest(orderId, "customer@example.com", "Order update", "Your order was received"));

        assertEquals(NotificationStatus.SENT, response.status());
        assertEquals("MOCK-EMAIL-123", response.providerReference());
        assertNotNull(response.id());
    }

    @Test
    void failedProviderOutcomeIsPersisted() {
        UUID orderId = UUID.randomUUID();
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(emailProvider.send(orderId, "customer@example.com", "Subject", "Message"))
                .thenReturn(new EmailProviderResult(false, null, "Mock email delivery failed"));

        NotificationResponse response = notificationService.createNotification(
                new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message"));

        assertEquals(NotificationStatus.FAILED, response.status());
        assertEquals("Mock email delivery failed", response.failureReason());
    }

    @Test
    void providerExceptionIsConvertedToSafeFailedOutcome() {
        UUID orderId = UUID.randomUUID();
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(emailProvider.send(any(), any(), any(), any())).thenThrow(new RuntimeException("secret provider detail"));

        NotificationResponse response = notificationService.createNotification(
                new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message"));

        assertEquals(NotificationStatus.FAILED, response.status());
        assertEquals("Email provider processing failed", response.failureReason());
    }

    @Test
    void nullProviderResultIsConvertedToFailedOutcome() {
        UUID orderId = UUID.randomUUID();
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
        when(emailProvider.send(any(), any(), any(), any())).thenReturn(null);

        NotificationResponse response = notificationService.createNotification(
                new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message"));

        assertEquals(NotificationStatus.FAILED, response.status());
        assertEquals("Email provider returned no result", response.failureReason());
    }

    @Test
    void nullRequestIsRejected() {
        InvalidNotificationException thrown = assertThrows(InvalidNotificationException.class,
                () -> notificationService.createNotification(null));
        assertEquals("Notification request is required", thrown.getMessage());
        verify(notificationRepository, never()).saveAndFlush(any());
        verify(emailProvider, never()).send(any(), any(), any(), any());
    }

    @Test
    void nullOrderIdIsRejected() {
        InvalidNotificationException thrown = assertThrows(InvalidNotificationException.class,
                () -> notificationService.createNotification(
                        new CreateNotificationRequest(null, "customer@example.com", "Subject", "Message")));
        assertEquals("Order ID is required", thrown.getMessage());
        verify(notificationRepository, never()).saveAndFlush(any());
        verify(emailProvider, never()).send(any(), any(), any(), any());
    }

    @Test
    void invalidRecipientIsRejected() {
        assertThrows(InvalidNotificationException.class, () -> notificationService.createNotification(
                new CreateNotificationRequest(UUID.randomUUID(), "not-an-email", "Subject", "Message")));
    }

    @Test
    void missingSubjectIsRejected() {
        assertThrows(InvalidNotificationException.class, () -> notificationService.createNotification(
                new CreateNotificationRequest(UUID.randomUUID(), "customer@example.com", " ", "Message")));
    }

    @Test
    void missingMessageIsRejected() {
        assertThrows(InvalidNotificationException.class, () -> notificationService.createNotification(
                new CreateNotificationRequest(UUID.randomUUID(), "customer@example.com", "Subject", " ")));
    }

    @Test
    void oversizedSubjectIsRejected() {
        assertThrows(InvalidNotificationException.class, () -> notificationService.createNotification(
                new CreateNotificationRequest(UUID.randomUUID(), "customer@example.com", "x".repeat(201), "Message")));
    }

    @Test
    void retrievesNotificationById() {
        UUID id = UUID.randomUUID();
        Notification notification = new Notification(UUID.randomUUID(), "customer@example.com", "Subject", "Message");
        when(notificationRepository.findById(id)).thenReturn(Optional.of(notification));

        NotificationResponse response = notificationService.getNotificationById(id);

        assertEquals(notification.getId(), response.id());
        assertEquals(NotificationStatus.PENDING, response.status());
    }

    @Test
    void missingNotificationReturnsNotFound() {
        UUID id = UUID.randomUUID();
        when(notificationRepository.findById(id)).thenReturn(Optional.empty());

        assertThrows(NotificationNotFoundException.class, () -> notificationService.getNotificationById(id));
    }

    @Test
    void retrievesNotificationsByOrderIdNewestFirstPage() {
        UUID orderId = UUID.randomUUID();
        Notification notification = new Notification(orderId, "customer@example.com", "Subject", "Message");
        Page<Notification> page = new PageImpl<>(List.of(notification));
        PageRequest pageable = PageRequest.of(0, 20, Sort.by(Sort.Order.desc("createdAt"), Sort.Order.desc("id")));
        when(notificationRepository.findByOrderId(orderId, pageable)).thenReturn(page);

        Page<NotificationResponse> response = notificationService.getNotificationsByOrderId(orderId, pageable);

        assertEquals(1, response.getContent().size());
        assertEquals(orderId, response.getContent().get(0).orderId());
    }

    @Test
    void initialRepositorySaveFailurePropagatesAndDoesNotInvokeProvider() {
        UUID orderId = UUID.randomUUID();
        DataIntegrityViolationException failure = new DataIntegrityViolationException("database write failed");
        when(notificationRepository.saveAndFlush(any(Notification.class))).thenThrow(failure);

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> notificationService.createNotification(
                        new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message")));

        assertSame(failure, thrown);
        verify(emailProvider, never()).send(any(), any(), any(), any());
    }

    @Test
    void finalRepositorySaveFailurePropagatesInsteadOfBecomingDeliveryFailure() {
        UUID orderId = UUID.randomUUID();
        DataIntegrityViolationException failure = new DataIntegrityViolationException("database update failed");
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0))
                .thenThrow(failure);
        when(emailProvider.send(orderId, "customer@example.com", "Subject", "Message"))
                .thenReturn(new EmailProviderResult(true, "MOCK-EMAIL-123", null));

        DataIntegrityViolationException thrown = assertThrows(DataIntegrityViolationException.class,
                () -> notificationService.createNotification(
                        new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message")));

        assertSame(failure, thrown);
    }

    @Test
    void pendingThenSentPersistenceSequenceIsVerified() {
        UUID orderId = UUID.randomUUID();
        AtomicInteger saveCount = new AtomicInteger();
        when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            if (saveCount.getAndIncrement() == 0) {
                assertEquals(NotificationStatus.PENDING, notification.getStatus());
            } else {
                assertEquals(NotificationStatus.SENT, notification.getStatus());
            }
            return notification;
        });
        when(emailProvider.send(orderId, "customer@example.com", "Subject", "Message"))
                .thenReturn(new EmailProviderResult(true, "MOCK-EMAIL-123", null));

        notificationService.createNotification(
                new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message"));

        verify(notificationRepository, times(2)).saveAndFlush(any(Notification.class));
        InOrder order = inOrder(notificationRepository, emailProvider);
        order.verify(notificationRepository).saveAndFlush(any(Notification.class));
        order.verify(emailProvider).send(orderId, "customer@example.com", "Subject", "Message");
        order.verify(notificationRepository).saveAndFlush(any(Notification.class));
    }

    @Test
    void pendingThenFailedPersistenceSequenceIsVerified() {
        UUID orderId = UUID.randomUUID();
        AtomicInteger saveCount = new AtomicInteger();
        when(notificationRepository.saveAndFlush(any(Notification.class))).thenAnswer(invocation -> {
            Notification notification = invocation.getArgument(0);
            if (saveCount.getAndIncrement() == 0) {
                assertEquals(NotificationStatus.PENDING, notification.getStatus());
            } else {
                assertEquals(NotificationStatus.FAILED, notification.getStatus());
            }
            return notification;
        });
        when(emailProvider.send(orderId, "customer@example.com", "Subject", "Message"))
                .thenReturn(new EmailProviderResult(false, null, "Mock email delivery failed"));

        notificationService.createNotification(
                new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message"));

        verify(notificationRepository, times(2)).saveAndFlush(any(Notification.class));
    }

    @Test
    void optimisticLockFailureOnFinalSavePropagates() {
        UUID orderId = UUID.randomUUID();
        OptimisticLockingFailureException failure =
                new OptimisticLockingFailureException("stale notification version");
        when(notificationRepository.saveAndFlush(any(Notification.class)))
                .thenAnswer(invocation -> invocation.getArgument(0))
                .thenThrow(failure);
        when(emailProvider.send(orderId, "customer@example.com", "Subject", "Message"))
                .thenReturn(new EmailProviderResult(true, "MOCK-EMAIL-123", null));

        OptimisticLockingFailureException thrown = assertThrows(OptimisticLockingFailureException.class,
                () -> notificationService.createNotification(
                        new CreateNotificationRequest(orderId, "customer@example.com", "Subject", "Message")));

        assertSame(failure, thrown);
    }
}
