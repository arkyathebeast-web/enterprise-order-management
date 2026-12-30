package com.enterprise.notification.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "notifications", indexes = {
        @Index(name = "idx_notifications_order_id", columnList = "order_id"),
        @Index(name = "idx_notifications_status", columnList = "status"),
        @Index(name = "idx_notifications_created_at", columnList = "created_at")
})
public class Notification implements Persistable<UUID> {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "order_id", nullable = false, updatable = false)
    private UUID orderId;

    @Column(nullable = false, length = 254)
    private String recipient;

    @Column(nullable = false, length = 200)
    private String subject;

    @Column(nullable = false, length = 5000)
    private String message;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private NotificationStatus status = NotificationStatus.PENDING;

    @Column(name = "provider_reference", length = 120)
    private String providerReference;

    @Column(name = "failure_reason", length = 500)
    private String failureReason;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @jakarta.persistence.Transient
    private boolean newEntity;

    protected Notification() {
    }

    public Notification(UUID orderId, String recipient, String subject, String message) {
        if (orderId == null) throw new IllegalArgumentException("Order ID is required");
        validateRecipient(recipient);
        validateSubject(subject);
        validateMessage(message);
        this.id = UUID.randomUUID();
        this.newEntity = true;
        this.orderId = orderId;
        this.recipient = recipient.trim();
        this.subject = subject.trim();
        this.message = message.trim();
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
        this.status = NotificationStatus.PENDING;
    }

    public static void validateRecipient(String recipient) {
        if (recipient == null || recipient.isBlank()) throw new IllegalArgumentException("Recipient email is required");
        if (recipient.trim().length() > 254) throw new IllegalArgumentException("Recipient email exceeds 254 characters");
        if (!recipient.trim().matches("^[A-Za-z0-9.!#$%&'*+/=?^_`{|}~-]+@[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?(?:\\.[A-Za-z0-9](?:[A-Za-z0-9-]{0,61}[A-Za-z0-9])?)+$")) {
            throw new IllegalArgumentException("Recipient must be a valid email address");
        }
    }

    public static void validateSubject(String subject) {
        if (subject == null || subject.isBlank()) throw new IllegalArgumentException("Subject is required");
        if (subject.trim().length() > 200) throw new IllegalArgumentException("Subject exceeds 200 characters");
    }

    public static void validateMessage(String message) {
        if (message == null || message.isBlank()) throw new IllegalArgumentException("Message is required");
        if (message.trim().length() > 5000) throw new IllegalArgumentException("Message exceeds 5000 characters");
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (id == null) id = UUID.randomUUID();
        if (createdAt == null) createdAt = now;
        if (version == null) version = 0L;
        updatedAt = now;
    }

    @PostPersist
    void onPersist() { newEntity = false; }

    @PostLoad
    void onLoad() { newEntity = false; }

    @PreUpdate
    void onUpdate() { updatedAt = Instant.now(); }

    public void complete(NotificationStatus resultStatus, String providerReference, String failureReason) {
        if (status != NotificationStatus.PENDING || resultStatus == NotificationStatus.PENDING) {
            throw new IllegalStateException("Notification can only transition from PENDING to a final status");
        }
        this.status = resultStatus;
        this.providerReference = providerReference;
        this.failureReason = failureReason;
        this.updatedAt = Instant.now();
    }

    @Override public UUID getId() { return id; }
    @Override public boolean isNew() { return newEntity; }
    public UUID getOrderId() { return orderId; }
    public String getRecipient() { return recipient; }
    public String getSubject() { return subject; }
    public String getMessage() { return message; }
    public NotificationStatus getStatus() { return status; }
    public String getProviderReference() { return providerReference; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
