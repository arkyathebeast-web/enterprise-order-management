package com.enterprise.inventory.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.enterprise.inventory.dto.InventoryResponse;
import com.enterprise.inventory.exception.DuplicateProductInventoryException;
import com.enterprise.inventory.exception.GlobalExceptionHandler;
import com.enterprise.inventory.exception.InsufficientStockException;
import com.enterprise.inventory.exception.InventoryNotFoundException;
import com.enterprise.inventory.exception.InvalidQuantityException;
import com.enterprise.inventory.exception.OptimisticLockConflictException;
import com.enterprise.inventory.service.InventoryService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = InventoryController.class)
@Import(GlobalExceptionHandler.class)
class InventoryControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private InventoryService inventoryService;

    private InventoryResponse response(UUID productId, int available, int reserved) {
        Instant timestamp = Instant.parse("2026-01-01T00:00:00Z");
        return new InventoryResponse(UUID.randomUUID(), productId, available, reserved, timestamp, timestamp, 0L);
    }

    @Test
    void createsInventoryAndReturns201() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.createInventory(any())).thenReturn(response(productId, 5, 0));

        mockMvc.perform(post("/api/inventory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","availableQuantity":5}
                                """.formatted(productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.productId").value(productId.toString()))
                .andExpect(jsonPath("$.availableQuantity").value(5));
    }

    @Test
    void duplicateProductInventoryReturns409() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.createInventory(any()))
                .thenThrow(new DuplicateProductInventoryException("Inventory for this product already exists"));

        mockMvc.perform(post("/api/inventory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s"}
                                """.formatted(productId)))
                .andExpect(status().isConflict());
    }

    @Test
    void retrievesInventoryByProductId() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.getInventoryByProductId(productId)).thenReturn(response(productId, 5, 2));

        mockMvc.perform(get("/api/inventory/{productId}", productId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(5))
                .andExpect(jsonPath("$.reservedQuantity").value(2));
    }

    @Test
    void missingInventoryReturns404() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.getInventoryByProductId(productId))
                .thenThrow(new InventoryNotFoundException("Inventory for this product was not found"));

        mockMvc.perform(get("/api/inventory/{productId}", productId))
                .andExpect(status().isNotFound());
    }

    @Test
    void paginatesAndSortsInventory() throws Exception {
        UUID productId = UUID.randomUUID();
        PageRequest pageable = PageRequest.of(1, 5,
                org.springframework.data.domain.Sort.by(org.springframework.data.domain.Sort.Direction.DESC,
                        "availableQuantity"));
        when(inventoryService.getAllInventory(any()))
                .thenReturn(new PageImpl<>(List.of(response(productId, 5, 2)), pageable, 6));

        mockMvc.perform(get("/api/inventory?page=1&size=5&sort=availableQuantity,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].productId").value(productId.toString()))
                .andExpect(jsonPath("$.totalElements").value(6));

        verify(inventoryService).getAllInventory(any());
    }

    @Test
    void rejectsPageSizeAboveMaximum() throws Exception {
        mockMvc.perform(get("/api/inventory?size=101"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void adjustsStock() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.adjustStock(eq(productId), eq(-2))).thenReturn(response(productId, 3, 1));

        mockMvc.perform(patch("/api/inventory/{productId}/adjust", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":-2}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(3))
                .andExpect(jsonPath("$.reservedQuantity").value(1));
    }

    @Test
    void reservesStockAndReturnsUpdatedInventory() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.reserveStock(eq(productId), eq(2))).thenReturn(response(productId, 3, 2));

        mockMvc.perform(post("/api/inventory/{productId}/reserve", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":2}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(3))
                .andExpect(jsonPath("$.reservedQuantity").value(2));
    }

    @Test
    void insufficientStockReturns409() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.reserveStock(eq(productId), eq(8)))
                .thenThrow(new InsufficientStockException("Available stock is insufficient for this reservation"));

        mockMvc.perform(post("/api/inventory/{productId}/reserve", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":8}
                                """))
                .andExpect(status().isConflict());
    }

    @Test
    void releasesReservedStock() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.releaseReservedStock(eq(productId), eq(1))).thenReturn(response(productId, 4, 1));

        mockMvc.perform(post("/api/inventory/{productId}/release", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":1}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(4))
                .andExpect(jsonPath("$.reservedQuantity").value(1));
    }

    @Test
    void confirmsReservedStock() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.confirmReservedStock(eq(productId), eq(2))).thenReturn(response(productId, 2, 0));

        mockMvc.perform(post("/api/inventory/{productId}/confirm", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":2}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.availableQuantity").value(2))
                .andExpect(jsonPath("$.reservedQuantity").value(0));
    }

    @Test
    void negativeInitialQuantityFailsValidation() throws Exception {
        mockMvc.perform(post("/api/inventory")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"productId":"%s","availableQuantity":-1}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.availableQuantity").exists());
    }

    @Test
    void zeroQuantityFailsValidation() throws Exception {
        mockMvc.perform(post("/api/inventory/{productId}/reserve", UUID.randomUUID())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":0}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidNegativeReservationReturns400() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.reserveStock(eq(productId), eq(-1)))
                .thenThrow(new InvalidQuantityException("Quantity must be greater than zero"));

        mockMvc.perform(post("/api/inventory/{productId}/reserve", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":-1}
                                """))
                .andExpect(status().isBadRequest());
    }

    @Test
    void optimisticLockConflictReturns409WithoutInternalDetails() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.reserveStock(eq(productId), eq(1)))
                .thenThrow(new OptimisticLockConflictException("safe conflict", new RuntimeException("SQL secret")));

        mockMvc.perform(post("/api/inventory/{productId}/reserve", productId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"quantity":1}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Inventory was updated concurrently; retry the operation"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("SQL"))));
    }

    @Test
    void unexpectedErrorsReturnSafe500() throws Exception {
        UUID productId = UUID.randomUUID();
        when(inventoryService.getInventoryByProductId(productId)).thenThrow(new RuntimeException("SQL secret"));

        mockMvc.perform(get("/api/inventory/{productId}", productId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"));
    }
}
