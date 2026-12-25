package com.enterprise.inventory.controller;

import java.util.Set;
import java.util.UUID;

import com.enterprise.inventory.dto.AdjustStockRequest;
import com.enterprise.inventory.dto.CreateInventoryRequest;
import com.enterprise.inventory.dto.InventoryResponse;
import com.enterprise.inventory.service.InventoryService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/inventory")
public class InventoryController {

    private static final int MAX_PAGE_SIZE = 100;
    private static final Set<String> SORTABLE_FIELDS = Set.of(
            "productId", "availableQuantity", "reservedQuantity", "createdAt", "updatedAt");

    private final InventoryService inventoryService;

    public InventoryController(InventoryService inventoryService) {
        this.inventoryService = inventoryService;
    }

    @PostMapping
    public ResponseEntity<InventoryResponse> createInventory(@Valid @RequestBody CreateInventoryRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(inventoryService.createInventory(request));
    }

    @GetMapping("/{productId}")
    public InventoryResponse getInventoryByProductId(@PathVariable UUID productId) {
        return inventoryService.getInventoryByProductId(productId);
    }

    @GetMapping
    public Page<InventoryResponse> getAllInventory(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(defaultValue = "productId,asc") String sort) {
        if (page < 0) {
            throw new IllegalArgumentException("Page index must not be negative");
        }
        if (size < 1 || size > MAX_PAGE_SIZE) {
            throw new IllegalArgumentException("Page size must be between 1 and " + MAX_PAGE_SIZE);
        }

        String[] parts = sort.split(",", -1);
        if (parts.length > 2) {
            throw new IllegalArgumentException("Sort parameter must use property,direction format");
        }
        String property = parts[0].trim();
        if (!SORTABLE_FIELDS.contains(property)) {
            throw new IllegalArgumentException("Sort property is not supported");
        }

        Sort.Direction direction = Sort.Direction.ASC;
        if (parts.length == 2) {
            String directionValue = parts[1].trim();
            if (!directionValue.equalsIgnoreCase("asc") && !directionValue.equalsIgnoreCase("desc")) {
                throw new IllegalArgumentException("Sort direction must be asc or desc");
            }
            direction = Sort.Direction.fromString(directionValue);
        }
        PageRequest pageable = PageRequest.of(page, size, Sort.by(direction, property));
        return inventoryService.getAllInventory(pageable);
    }

    @PatchMapping("/{productId}/adjust")
    public InventoryResponse adjustStock(@PathVariable UUID productId,
            @Valid @RequestBody AdjustStockRequest request) {
        return inventoryService.adjustStock(productId, request.quantity());
    }

    @PostMapping("/{productId}/reserve")
    public InventoryResponse reserveStock(@PathVariable UUID productId,
            @Valid @RequestBody AdjustStockRequest request) {
        return inventoryService.reserveStock(productId, request.quantity());
    }

    @PostMapping("/{productId}/release")
    public InventoryResponse releaseReservedStock(@PathVariable UUID productId,
            @Valid @RequestBody AdjustStockRequest request) {
        return inventoryService.releaseReservedStock(productId, request.quantity());
    }

    @PostMapping("/{productId}/confirm")
    public InventoryResponse confirmReservedStock(@PathVariable UUID productId,
            @Valid @RequestBody AdjustStockRequest request) {
        return inventoryService.confirmReservedStock(productId, request.quantity());
    }
}
