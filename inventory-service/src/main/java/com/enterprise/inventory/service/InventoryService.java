package com.enterprise.inventory.service;

import java.sql.SQLException;
import java.util.Locale;
import java.util.UUID;

import com.enterprise.inventory.dto.CreateInventoryRequest;
import com.enterprise.inventory.dto.InventoryResponse;
import com.enterprise.inventory.entity.Inventory;
import com.enterprise.inventory.exception.DuplicateProductInventoryException;
import com.enterprise.inventory.exception.InsufficientStockException;
import com.enterprise.inventory.exception.InventoryNotFoundException;
import com.enterprise.inventory.exception.InvalidQuantityException;
import com.enterprise.inventory.exception.OptimisticLockConflictException;
import com.enterprise.inventory.repository.InventoryRepository;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import jakarta.persistence.OptimisticLockException;

@Service
public class InventoryService {

    private static final String PRODUCT_CONSTRAINT = "uk_inventory_product_id";

    private final InventoryRepository inventoryRepository;

    public InventoryService(InventoryRepository inventoryRepository) {
        this.inventoryRepository = inventoryRepository;
    }

    @Transactional
    public InventoryResponse createInventory(CreateInventoryRequest request) {
        if (request == null) {
            throw new InvalidQuantityException("Inventory request is required");
        }
        if (request.productId() == null) {
            throw new InvalidQuantityException("Product ID is required");
        }
        int available = request.availableQuantity() == null ? 0 : request.availableQuantity();
        int reserved = request.reservedQuantity() == null ? 0 : request.reservedQuantity();
        if (available < 0 || reserved < 0) {
            throw new InvalidQuantityException("Initial quantities must not be negative");
        }
        if (inventoryRepository.existsByProductId(request.productId())) {
            throw duplicateInventory();
        }

        Inventory inventory = new Inventory(request.productId(), available, reserved);
        try {
            return toResponse(inventoryRepository.saveAndFlush(inventory));
        } catch (DataIntegrityViolationException exception) {
            if (isProductIdConstraintViolation(exception)) {
                throw duplicateInventory();
            }
            throw exception;
        } catch (OptimisticLockingFailureException | OptimisticLockException exception) {
            throw optimisticConflict(exception);
        }
    }

    @Transactional(readOnly = true)
    public InventoryResponse getInventoryByProductId(UUID productId) {
        return inventoryRepository.findByProductId(productId)
                .map(this::toResponse)
                .orElseThrow(() -> notFound());
    }

    @Transactional(readOnly = true)
    public Page<InventoryResponse> getAllInventory(Pageable pageable) {
        return inventoryRepository.findAll(pageable).map(this::toResponse);
    }

    @Transactional
    public InventoryResponse adjustStock(UUID productId, Integer quantityChange) {
        if (quantityChange == null || quantityChange == 0) {
            throw new InvalidQuantityException("Adjustment quantity must not be null or zero");
        }
        Inventory inventory = findInventory(productId);
        long adjustedQuantity = (long) inventory.getAvailableQuantity() + quantityChange;
        if (adjustedQuantity < 0) {
            throw new InsufficientStockException("Adjustment would reduce available stock below zero");
        }
        if (adjustedQuantity > Integer.MAX_VALUE) {
            throw new InvalidQuantityException("Adjusted quantity exceeds the supported range");
        }
        inventory.adjustAvailableQuantity(quantityChange);
        return saveInventory(inventory);
    }

    @Transactional
    public InventoryResponse reserveStock(UUID productId, Integer quantity) {
        validatePositiveQuantity(quantity);
        Inventory inventory = findInventory(productId);
        if (inventory.getAvailableQuantity() < quantity) {
            throw new InsufficientStockException("Available stock is insufficient for this reservation");
        }
        if ((long) inventory.getReservedQuantity() + quantity > Integer.MAX_VALUE) {
            throw new InvalidQuantityException("Reserved quantity exceeds the supported range");
        }
        inventory.reserve(quantity);
        return saveInventory(inventory);
    }

    @Transactional
    public InventoryResponse releaseReservedStock(UUID productId, Integer quantity) {
        validatePositiveQuantity(quantity);
        Inventory inventory = findInventory(productId);
        if (inventory.getReservedQuantity() < quantity) {
            throw new InsufficientStockException("Reserved stock is insufficient for this release");
        }
        if ((long) inventory.getAvailableQuantity() + quantity > Integer.MAX_VALUE) {
            throw new InvalidQuantityException("Available quantity exceeds the supported range");
        }
        inventory.release(quantity);
        return saveInventory(inventory);
    }

    @Transactional
    public InventoryResponse confirmReservedStock(UUID productId, Integer quantity) {
        validatePositiveQuantity(quantity);
        Inventory inventory = findInventory(productId);
        if (inventory.getReservedQuantity() < quantity) {
            throw new InsufficientStockException("Reserved stock is insufficient for this confirmation");
        }
        inventory.confirm(quantity);
        return saveInventory(inventory);
    }

    private Inventory findInventory(UUID productId) {
        return inventoryRepository.findByProductId(productId)
                .orElseThrow(this::notFound);
    }

    private InventoryResponse saveInventory(Inventory inventory) {
        try {
            return toResponse(inventoryRepository.saveAndFlush(inventory));
        } catch (OptimisticLockingFailureException | OptimisticLockException exception) {
            throw optimisticConflict(exception);
        }
    }

    private void validatePositiveQuantity(Integer quantity) {
        if (quantity == null || quantity <= 0) {
            throw new InvalidQuantityException("Quantity must be greater than zero");
        }
    }

    private InventoryNotFoundException notFound() {
        return new InventoryNotFoundException("Inventory for this product was not found");
    }

    private DuplicateProductInventoryException duplicateInventory() {
        return new DuplicateProductInventoryException("Inventory for this product already exists");
    }

    private OptimisticLockConflictException optimisticConflict(RuntimeException cause) {
        return new OptimisticLockConflictException("Inventory was updated concurrently; retry the operation", cause);
    }

    private boolean isProductIdConstraintViolation(DataIntegrityViolationException exception) {
        boolean hasUniqueViolation = false;
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && message.toLowerCase(Locale.ROOT).contains(PRODUCT_CONSTRAINT)) {
                return true;
            }
            if (current instanceof SQLException sqlException && "23505".equals(sqlException.getSQLState())) {
                hasUniqueViolation = true;
            }
            current = current.getCause();
        }
        return hasUniqueViolation && exception.getMessage() != null
                && exception.getMessage().toLowerCase(Locale.ROOT).contains("product_id");
    }

    private InventoryResponse toResponse(Inventory inventory) {
        return new InventoryResponse(inventory.getId(), inventory.getProductId(), inventory.getAvailableQuantity(),
                inventory.getReservedQuantity(), inventory.getCreatedAt(), inventory.getUpdatedAt(), inventory.getVersion());
    }
}
