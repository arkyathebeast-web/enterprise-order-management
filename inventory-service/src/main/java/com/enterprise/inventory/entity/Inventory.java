package com.enterprise.inventory.entity;

import java.time.Instant;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Index;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import jakarta.persistence.Id;
import jakarta.persistence.Transient;
import jakarta.persistence.Version;
import org.springframework.data.domain.Persistable;

@Entity
@Table(name = "inventory", indexes = {
        @Index(name = "idx_inventory_created_at", columnList = "created_at")
})
public class Inventory implements Persistable<UUID> {

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @Column(name = "product_id", nullable = false, unique = true, updatable = false)
    private UUID productId;

    @Column(name = "available_quantity", nullable = false)
    private Integer availableQuantity = 0;

    @Column(name = "reserved_quantity", nullable = false)
    private Integer reservedQuantity = 0;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    @Version
    @Column(nullable = false)
    private Long version;

    @Transient
    private boolean newEntity;

    protected Inventory() {
    }

    public Inventory(UUID productId, int availableQuantity, int reservedQuantity) {
        if (productId == null || availableQuantity < 0 || reservedQuantity < 0) {
            throw new IllegalArgumentException("Product ID is required and quantities must not be negative");
        }
        this.id = UUID.randomUUID();
        this.newEntity = true;
        this.productId = productId;
        this.availableQuantity = availableQuantity;
        this.reservedQuantity = reservedQuantity;
        Instant now = Instant.now();
        this.createdAt = now;
        this.updatedAt = now;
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
        updatedAt = now;
    }

    @PostPersist
    void onPersist() {
        newEntity = false;
    }

    @PostLoad
    void onLoad() {
        newEntity = false;
    }

    @PreUpdate
    void onUpdate() {
        updatedAt = Instant.now();
    }

    @Override
    public UUID getId() { return id; }
    @Override
    public boolean isNew() { return newEntity; }
    public UUID getProductId() { return productId; }
    public Integer getAvailableQuantity() { return availableQuantity; }
    public Integer getReservedQuantity() { return reservedQuantity; }
    public Instant getCreatedAt() { return createdAt; }
    public Instant getUpdatedAt() { return updatedAt; }
    public Long getVersion() { return version; }

    public void adjustAvailableQuantity(int quantityChange) {
        requirePositiveResult((long) availableQuantity + quantityChange);
        availableQuantity += quantityChange;
        updatedAt = Instant.now();
    }

    public void reserve(int quantity) {
        requirePositive(quantity);
        if (availableQuantity < quantity) {
            throw new IllegalStateException("Reservation exceeds available quantity");
        }
        requireIntRange((long) reservedQuantity + quantity);
        availableQuantity -= quantity;
        reservedQuantity += quantity;
        updatedAt = Instant.now();
    }

    public void release(int quantity) {
        requirePositive(quantity);
        if (reservedQuantity < quantity) {
            throw new IllegalStateException("Release exceeds reserved quantity");
        }
        requireIntRange((long) availableQuantity + quantity);
        reservedQuantity -= quantity;
        availableQuantity += quantity;
        updatedAt = Instant.now();
    }

    public void confirm(int quantity) {
        requirePositive(quantity);
        if (reservedQuantity < quantity) {
            throw new IllegalStateException("Confirmation exceeds reserved quantity");
        }
        reservedQuantity -= quantity;
        updatedAt = Instant.now();
    }

    private void requirePositiveResult(long result) {
        if (result < 0) {
            throw new IllegalArgumentException("Available quantity must not become negative");
        }
        requireIntRange(result);
    }

    private void requirePositive(int quantity) {
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }
    }

    private void requireIntRange(long quantity) {
        if (quantity > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("Quantity exceeds the supported integer range");
        }
    }
}
