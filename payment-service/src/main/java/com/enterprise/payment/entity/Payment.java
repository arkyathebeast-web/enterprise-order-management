package com.enterprise.payment.entity;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "payments", indexes = {
        @Index(name = "idx_payments_status", columnList = "status"),
        @Index(name = "idx_payments_created_at", columnList = "created_at")
})
public class Payment implements Persistable<UUID> {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "order_id", nullable = false, unique = true, updatable = false)
    private UUID orderId;

    @Column(nullable = false, precision = 19, scale = 2)
    private BigDecimal amount;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private PaymentStatus status = PaymentStatus.PENDING;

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

    protected Payment() {
    }

    public Payment(UUID orderId, BigDecimal amount) {
        if (orderId == null) {
            throw new IllegalArgumentException("Order ID is required");
        }
        validateAmount(amount);
        this.id = UUID.randomUUID();
        this.newEntity = true;
        this.orderId = orderId;
        this.amount = amount;
        this.status = PaymentStatus.PENDING;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
    }

    public static void validateAmount(BigDecimal amount) {
        if (amount == null || amount.signum() <= 0) {
            throw new IllegalArgumentException("Payment amount must be greater than zero");
        }
        if (amount.scale() > 2) {
            throw new IllegalArgumentException("Payment amount must have at most 2 fractional digits");
        }
        BigDecimal normalized = amount.stripTrailingZeros();
        if (normalized.precision() - normalized.scale() > 17) {
            throw new IllegalArgumentException("Payment amount exceeds the supported NUMERIC(19,2) range");
        }
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (id == null) {
            id = UUID.randomUUID();
        }
        if (createdAt == null) {
            createdAt = now;
        }
        if (version == null) {
            version = 0L;
        }
        updatedAt = now;
    }

    @jakarta.persistence.PostPersist
    void onPersist() {
        newEntity = false;
    }

    @jakarta.persistence.PostLoad
    void onLoad() {
        newEntity = false;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    public void complete(PaymentStatus resultStatus, String providerReference, String failureReason) {
        if (status != PaymentStatus.PENDING || resultStatus == PaymentStatus.PENDING) {
            throw new IllegalStateException("Payment can only transition from PENDING to a final status");
        }
        this.status = resultStatus;
        this.providerReference = providerReference;
        this.failureReason = failureReason;
        this.updatedAt = Instant.now();
    }

    @Override
    public UUID getId() { return id; }
    @Override
    public boolean isNew() { return newEntity; }
    public UUID getOrderId() { return orderId; }
    public BigDecimal getAmount() { return amount; }
    public PaymentStatus getStatus() { return status; }
    public String getProviderReference() { return providerReference; }
    public String getFailureReason() { return failureReason; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }
}
