package com.enterprise.order.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.enterprise.order.dto.OrderItemResponse;
import com.enterprise.order.dto.OrderResponse;
import com.enterprise.order.entity.OrderStatus;
import com.enterprise.order.exception.GlobalExceptionHandler;
import com.enterprise.order.exception.OrderConflictException;
import com.enterprise.order.exception.OrderNotFoundException;
import com.enterprise.order.exception.ProductInformationUnavailableException;
import com.enterprise.order.exception.ProductServiceUnavailableException;
import com.enterprise.order.service.OrderService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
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

@WebMvcTest(controllers = OrderController.class)
@Import(GlobalExceptionHandler.class)
class OrderControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private OrderService orderService;

    private OrderResponse response(UUID orderId, UUID customerId, UUID productId, OrderStatus status) {
        Instant timestamp = Instant.parse("2026-01-01T00:00:00Z");
        var item = new OrderItemResponse(UUID.randomUUID(), productId, "Keyboard", "SKU-1",
                new BigDecimal("99.99"), 2, new BigDecimal("199.98"));
        return new OrderResponse(orderId, customerId, status, new BigDecimal("199.98"), "INR",
                timestamp, timestamp, List.of(item));
    }

    @Test
    void createsOrderAndReturns201() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(orderService.createOrder(any())).thenReturn(response(orderId, customerId, productId, OrderStatus.CREATED));

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[{"productId":"%s","quantity":2}]}
                                """.formatted(customerId, productId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(orderId.toString()))
                .andExpect(jsonPath("$.totalAmount").value(199.98))
                .andExpect(jsonPath("$.items[0].quantity").value(2));
    }

    @Test
    void rejectsEmptyAndInvalidOrderItems() throws Exception {
        UUID customerId = UUID.randomUUID();
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[]}
                                """.formatted(customerId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.items").exists());

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[{"productId":"%s","quantity":0}]}
                                """.formatted(customerId, UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors['items[0].quantity']").exists());
    }

    @Test
    void rejectsMissingCustomerIdAndProductId() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"items":[{"quantity":1}]}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.customerId").exists())
                .andExpect(jsonPath("$.validationErrors['items[0].productId']").exists());
    }

    @Test
    void productInformationUnavailableReturns422() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(orderService.createOrder(any())).thenThrow(new ProductInformationUnavailableException(
                "Product information is unavailable for product " + productId));

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[{"productId":"%s","quantity":1}]}
                                """.formatted(customerId, productId)))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("unavailable")));
    }

    @Test
    void retrievesOrderById() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(orderService.getOrderById(orderId)).thenReturn(response(orderId, customerId, productId, OrderStatus.CREATED));

        mockMvc.perform(get("/api/orders/{id}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customerId").value(customerId.toString()))
                .andExpect(jsonPath("$.status").value("CREATED"));
    }

    @Test
    void missingOrderReturns404() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderService.getOrderById(orderId)).thenThrow(new OrderNotFoundException("Order not found"));

        mockMvc.perform(get("/api/orders/{id}", orderId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Order not found"));
    }

    @Test
    void paginatesAndSortsOrders() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        PageRequest pageable = PageRequest.of(1, 5, Sort.by(Sort.Direction.DESC, "createdAt"));
        when(orderService.getAllOrders(any())).thenReturn(new PageImpl<>(
                List.of(response(orderId, customerId, productId, OrderStatus.CREATED)), pageable, 6));

        mockMvc.perform(get("/api/orders?page=1&size=5&sort=createdAt,desc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(orderId.toString()))
                .andExpect(jsonPath("$.totalElements").value(6));

        verify(orderService).getAllOrders(any());
    }

    @Test
    void rejectsInvalidPagination() throws Exception {
        mockMvc.perform(get("/api/orders?page=-1&size=20&sort=createdAt,desc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders?page=0&size=101&sort=createdAt,desc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders?page=0&size=0&sort=createdAt,desc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders?page=0&size=20&sort=description,asc"))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/orders?page=0&size=20&sort=createdAt,sideways"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void cancelsOrderSuccessfully() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(orderService.cancelOrder(eq(orderId))).thenReturn(response(orderId, customerId, productId, OrderStatus.CANCELLED));

        mockMvc.perform(patch("/api/orders/{id}/cancel", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
    }

    @Test
    void repeatedCancellationAndInvalidTransitionReturn409() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderService.cancelOrder(orderId)).thenThrow(
                new OrderConflictException("Order is already cancelled or cannot be cancelled"));

        mockMvc.perform(patch("/api/orders/{id}/cancel", orderId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("cancelled")));
    }

    @Test
    void malformedUuidReturns400() throws Exception {
        mockMvc.perform(get("/api/orders/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));
        mockMvc.perform(patch("/api/orders/not-a-uuid/cancel"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));
    }

    @Test
    void unexpectedExceptionReturnsSafe500() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderService.getOrderById(orderId)).thenThrow(new RuntimeException("sensitive SQL details"));

        mockMvc.perform(get("/api/orders/{id}", orderId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void rejectsNullOrderItemElement() throws Exception {
        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[null]}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors['items[0]']").exists());
    }

    @Test
    void rejectsDuplicateProductIdsWith400() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(orderService.createOrder(any())).thenThrow(
                new IllegalArgumentException("Duplicate product ID: " + productId));

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[{"productId":"%s","quantity":1},{"productId":"%s","quantity":2}]}
                                """.formatted(customerId, productId, productId)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("Duplicate product ID")));
    }

    @Test
    void oversizedOrderValueReturns400() throws Exception {
        when(orderService.createOrder(any())).thenThrow(
                new com.enterprise.order.exception.InvalidOrderException("Order total exceeds the supported NUMERIC(19,2) range"));

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[{"productId":"%s","quantity":1}]}
                                """.formatted(UUID.randomUUID(), UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("NUMERIC")));
    }

    @Test
    void optimisticLockFailureReturns409() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(orderService.cancelOrder(orderId)).thenThrow(
                new OrderConflictException("The order was modified concurrently; reload and retry"));

        mockMvc.perform(patch("/api/orders/{id}/cancel", orderId))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("concurrently")));
    }

    @Test
    void productServiceFailureReturns503() throws Exception {
        UUID customerId = UUID.randomUUID();
        UUID productId = UUID.randomUUID();
        when(orderService.createOrder(any())).thenThrow(
                new ProductServiceUnavailableException("Product Service is currently unavailable"));

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"customerId":"%s","items":[{"productId":"%s","quantity":1}]}
                                """.formatted(customerId, productId)))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.message").value("Product information is temporarily unavailable"));
    }

}