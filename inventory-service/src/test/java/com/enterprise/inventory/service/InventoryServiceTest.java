package com.enterprise.inventory.service;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.enterprise.inventory.dto.CreateInventoryRequest;
import com.enterprise.inventory.entity.Inventory;
import com.enterprise.inventory.exception.DuplicateProductInventoryException;
import com.enterprise.inventory.exception.InsufficientStockException;
import com.enterprise.inventory.exception.InventoryNotFoundException;
import com.enterprise.inventory.exception.InvalidQuantityException;
import com.enterprise.inventory.exception.OptimisticLockConflictException;
import com.enterprise.inventory.repository.InventoryRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.orm.ObjectOptimisticLockingFailureException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class InventoryServiceTest {

    @Mock
    private InventoryRepository inventoryRepository;

    @InjectMocks
    private InventoryService inventoryService;

    private Inventory inventory(int available, int reserved) {
        return new Inventory(UUID.randomUUID(), available, reserved);
    }

    @Test
    void createsInventoryWithDefaultQuantities() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.existsByProductId(productId)).thenReturn(false);
        when(inventoryRepository.saveAndFlush(any(Inventory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = inventoryService.createInventory(new CreateInventoryRequest(productId, null, null));

        assertEquals(productId, response.productId());
        assertEquals(0, response.availableQuantity());
        assertEquals(0, response.reservedQuantity());
    }

    @Test
    void createsInventoryWithNonNegativeInitialQuantities() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.existsByProductId(productId)).thenReturn(false);
        when(inventoryRepository.saveAndFlush(any(Inventory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var response = inventoryService.createInventory(new CreateInventoryRequest(productId, 12, 3));

        assertEquals(12, response.availableQuantity());
        assertEquals(3, response.reservedQuantity());
    }

    @Test
    void rejectsDuplicateProductInventory() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.existsByProductId(productId)).thenReturn(true);

        assertThrows(DuplicateProductInventoryException.class,
                () -> inventoryService.createInventory(new CreateInventoryRequest(productId, 0, 0)));
    }

    @Test
    void mapsDatabaseProductUniqueConstraintToConflictException() {
        UUID productId = UUID.randomUUID();
        SQLException cause = new SQLException("duplicate key violates uk_inventory_product_id", "23505");
        when(inventoryRepository.existsByProductId(productId)).thenReturn(false);
        when(inventoryRepository.saveAndFlush(any(Inventory.class)))
                .thenThrow(new DataIntegrityViolationException("Could not execute statement", cause));

        assertThrows(DuplicateProductInventoryException.class,
                () -> inventoryService.createInventory(new CreateInventoryRequest(productId, 0, 0)));
    }

    @Test
    void rejectsNegativeInitialQuantities() {
        assertThrows(InvalidQuantityException.class,
                () -> inventoryService.createInventory(new CreateInventoryRequest(UUID.randomUUID(), -1, 0)));
    }

    @Test
    void retrievesInventoryByProductId() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(8, 2);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));

        assertEquals(8, inventoryService.getInventoryByProductId(productId).availableQuantity());
    }

    @Test
    void missingInventoryRaisesNotFound() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.empty());

        assertThrows(InventoryNotFoundException.class, () -> inventoryService.getInventoryByProductId(productId));
    }

    @Test
    void returnsInventoryPageWithRequestedSort() {
        PageRequest pageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.DESC, "availableQuantity"));
        Inventory record = inventory(8, 2);
        when(inventoryRepository.findAll(pageable)).thenReturn(new PageImpl<>(List.of(record), pageable, 6));

        var page = inventoryService.getAllInventory(pageable);

        assertEquals(6, page.getTotalElements());
        assertEquals(8, page.getContent().get(0).availableQuantity());
        verify(inventoryRepository).findAll(pageable);
    }

    @Test
    void adjustsAvailableStockWithoutChangingReservedQuantity() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(10, 4);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));
        when(inventoryRepository.saveAndFlush(record)).thenReturn(record);

        var response = inventoryService.adjustStock(productId, -3);

        assertEquals(7, response.availableQuantity());
        assertEquals(4, response.reservedQuantity());
    }

    @Test
    void rejectsAdjustmentThatWouldMakeAvailableStockNegative() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(inventory(2, 1)));

        assertThrows(InsufficientStockException.class, () -> inventoryService.adjustStock(productId, -3));
    }

    @Test
    void rejectsZeroAdjustment() {
        assertThrows(InvalidQuantityException.class, () -> inventoryService.adjustStock(UUID.randomUUID(), 0));
    }

    @Test
    void reservesStockByMovingItToReservedQuantity() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(9, 1);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));
        when(inventoryRepository.saveAndFlush(record)).thenReturn(record);

        var response = inventoryService.reserveStock(productId, 4);

        assertEquals(5, response.availableQuantity());
        assertEquals(5, response.reservedQuantity());
    }

    @Test
    void rejectsReservationWhenAvailableStockIsInsufficient() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(inventory(2, 0)));

        assertThrows(InsufficientStockException.class, () -> inventoryService.reserveStock(productId, 3));
    }

    @Test
    void rejectsZeroAndNegativeReservationQuantities() {
        assertThrows(InvalidQuantityException.class, () -> inventoryService.reserveStock(UUID.randomUUID(), 0));
        assertThrows(InvalidQuantityException.class, () -> inventoryService.reserveStock(UUID.randomUUID(), -1));
    }

    @Test
    void releasesReservedStockBackToAvailable() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(2, 7);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));
        when(inventoryRepository.saveAndFlush(record)).thenReturn(record);

        var response = inventoryService.releaseReservedStock(productId, 3);

        assertEquals(5, response.availableQuantity());
        assertEquals(4, response.reservedQuantity());
    }

    @Test
    void rejectsReleaseWhenReservedStockIsInsufficient() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(inventory(2, 1)));

        assertThrows(InsufficientStockException.class, () -> inventoryService.releaseReservedStock(productId, 2));
    }

    @Test
    void confirmsReservedStockWithoutIncreasingAvailableStock() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(4, 6);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));
        when(inventoryRepository.saveAndFlush(record)).thenReturn(record);

        var response = inventoryService.confirmReservedStock(productId, 5);

        assertEquals(4, response.availableQuantity());
        assertEquals(1, response.reservedQuantity());
    }

    @Test
    void rejectsConfirmationWhenReservedStockIsInsufficient() {
        UUID productId = UUID.randomUUID();
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(inventory(0, 1)));

        assertThrows(InsufficientStockException.class, () -> inventoryService.confirmReservedStock(productId, 2));
    }

    @Test
    void mapsOptimisticLockFailureToControlledConflict() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(5, 0);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));
        when(inventoryRepository.saveAndFlush(record))
                .thenThrow(new ObjectOptimisticLockingFailureException(Inventory.class, record.getId()));

        assertThrows(OptimisticLockConflictException.class, () -> inventoryService.reserveStock(productId, 1));
    }

    @Test
    void stockTransitionsPreserveNonNegativeQuantitiesAndPhysicalStockRules() {
        UUID productId = UUID.randomUUID();
        Inventory record = inventory(10, 0);
        when(inventoryRepository.findByProductId(productId)).thenReturn(Optional.of(record));
        when(inventoryRepository.saveAndFlush(any(Inventory.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        var reserved = inventoryService.reserveStock(productId, 6);
        assertEquals(4, reserved.availableQuantity());
        assertEquals(6, reserved.reservedQuantity());

        var released = inventoryService.releaseReservedStock(productId, 2);
        assertEquals(6, released.availableQuantity());
        assertEquals(4, released.reservedQuantity());

        var confirmed = inventoryService.confirmReservedStock(productId, 3);
        assertEquals(6, confirmed.availableQuantity());
        assertEquals(1, confirmed.reservedQuantity());
        assertEquals(7, confirmed.availableQuantity() + confirmed.reservedQuantity());
    }
}
