package com.enterprise.order.entity;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.UUID;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.Index;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;

@Entity
@Table(name = "order_items", indexes = {
        @Index(name = "idx_order_items_order_id", columnList = "order_id"),
        @Index(name = "idx_order_items_product_id", columnList = "product_id")
})
public class OrderItem {

    private static final BigDecimal NUMERIC_19_2_MAX = new BigDecimal("99999999999999999.99");

    @Id
    @Column(nullable = false, updatable = false)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "order_id", nullable = false)
    private Order order;

    @Column(name = "product_id", nullable = false, updatable = false)
    private UUID productId;

    @Column(name = "product_name", nullable = false, length = 200)
    private String productName;

    @Column(nullable = false, length = 64)
    private String sku;

    @Column(name = "unit_price", nullable = false, precision = 19, scale = 2)
    private BigDecimal unitPrice;

    @Column(nullable = false)
    private int quantity;

    @Column(name = "line_total", nullable = false, precision = 19, scale = 2)
    private BigDecimal lineTotal;

    protected OrderItem() {
    }

    public OrderItem(UUID productId, String productName, String sku, BigDecimal unitPrice, int quantity) {
        if (productId == null) {
            throw new IllegalArgumentException("Product ID is required");
        }
        if (productName == null || productName.isBlank()) {
            throw new IllegalArgumentException("Product name snapshot is required");
        }
        if (sku == null || sku.isBlank()) {
            throw new IllegalArgumentException("SKU snapshot is required");
        }
        if (unitPrice == null || unitPrice.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException("Unit price must be non-negative");
        }
        if (quantity <= 0) {
            throw new IllegalArgumentException("Quantity must be greater than zero");
        }

        BigDecimal roundedUnitPrice = unitPrice.setScale(2, RoundingMode.HALF_UP);
        validateNumeric19Scale2(roundedUnitPrice, "Unit price");

        BigDecimal calculatedLineTotal = roundedUnitPrice
                .multiply(BigDecimal.valueOf(quantity))
                .setScale(2, RoundingMode.HALF_UP);
        validateNumeric19Scale2(calculatedLineTotal, "Line total");

        this.id = UUID.randomUUID();
        this.productId = productId;
        this.productName = productName.trim();
        this.sku = sku.trim();
        this.unitPrice = roundedUnitPrice;
        this.quantity = quantity;
        this.lineTotal = calculatedLineTotal;
    }

    public static void validateNumeric19Scale2(BigDecimal amount, String fieldName) {
        if (amount == null || amount.compareTo(BigDecimal.ZERO) < 0) {
            throw new IllegalArgumentException(fieldName + " must be non-negative");
        }
        BigDecimal normalized = amount.setScale(2, RoundingMode.HALF_UP);
        if (normalized.compareTo(NUMERIC_19_2_MAX) > 0) {
            throw new IllegalArgumentException(fieldName + " exceeds the supported NUMERIC(19,2) range");
        }
    }

    @PrePersist
    void onCreate() {
        if (id == null) {
            id = UUID.randomUUID();
        }
    }

    void setOrder(Order order) {
        this.order = order;
    }

    public UUID getId() { return id; }
    public Order getOrder() { return order; }
    public UUID getProductId() { return productId; }
    public String getProductName() { return productName; }
    public String getSku() { return sku; }
    public BigDecimal getUnitPrice() { return unitPrice; }
    public int getQuantity() { return quantity; }
    public BigDecimal getLineTotal() { return lineTotal; }
}