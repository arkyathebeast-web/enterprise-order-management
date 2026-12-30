package com.enterprise.payment.controller;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import com.enterprise.payment.dto.PaymentResponse;
import com.enterprise.payment.entity.PaymentStatus;
import com.enterprise.payment.exception.DuplicatePaymentException;
import com.enterprise.payment.exception.GlobalExceptionHandler;
import com.enterprise.payment.exception.PaymentNotFoundException;
import com.enterprise.payment.service.PaymentService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = PaymentController.class)
@Import(GlobalExceptionHandler.class)
class PaymentControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private PaymentService paymentService;

    private PaymentResponse response(UUID id, UUID orderId, PaymentStatus paymentStatus) {
        Instant timestamp = Instant.parse("2026-01-01T00:00:00Z");
        return new PaymentResponse(id, orderId, new BigDecimal("25.50"), paymentStatus,
                paymentStatus == PaymentStatus.SUCCESS ? "MOCK-REF" : null,
                paymentStatus == PaymentStatus.FAILED ? "Mock payment processing failed" : null,
                timestamp, timestamp, 0L);
    }

    @Test
    void createsPaymentAndReturns201() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        when(paymentService.createPayment(any())).thenReturn(response(paymentId, orderId, PaymentStatus.SUCCESS));

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":25.50}
                                """.formatted(orderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(paymentId.toString()))
                .andExpect(jsonPath("$.orderId").value(orderId.toString()))
                .andExpect(jsonPath("$.amount").value(25.50))
                .andExpect(jsonPath("$.status").value("SUCCESS"))
                .andExpect(jsonPath("$.providerReference").value("MOCK-REF"));
        verify(paymentService).createPayment(any());
    }

    @Test
    void failedPaymentResultIsReturnedAsCreatedResource() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID paymentId = UUID.randomUUID();
        when(paymentService.createPayment(any())).thenReturn(response(paymentId, orderId, PaymentStatus.FAILED));

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":25.50}
                                """.formatted(orderId)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("FAILED"))
                .andExpect(jsonPath("$.failureReason").value("Mock payment processing failed"));
    }

    @Test
    void zeroAmountIsRejectedByValidation() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":0}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.amount").exists());
        verifyNoInteractions(paymentService);
    }

    @Test
    void excessiveAmountScaleIsRejectedWithoutRounding() throws Exception {
        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":1.001}
                                """.formatted(UUID.randomUUID())))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(paymentService);
    }

    @Test
    void duplicateOrderPaymentReturns409() throws Exception {
        UUID orderId = UUID.randomUUID();
        when(paymentService.createPayment(any()))
                .thenThrow(new DuplicatePaymentException("A payment for this order already exists"));

        mockMvc.perform(post("/api/payments")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"orderId":"%s","amount":25.50}
                                """.formatted(orderId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("A payment for this order already exists"));
    }

    @Test
    void retrievesPaymentById() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(paymentService.getPaymentById(paymentId)).thenReturn(response(paymentId, orderId, PaymentStatus.SUCCESS));

        mockMvc.perform(get("/api/payments/{paymentId}", paymentId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(paymentId.toString()));
        verify(paymentService).getPaymentById(paymentId);
    }

    @Test
    void retrievesPaymentByOrderId() throws Exception {
        UUID paymentId = UUID.randomUUID();
        UUID orderId = UUID.randomUUID();
        when(paymentService.getPaymentByOrderId(orderId)).thenReturn(response(paymentId, orderId, PaymentStatus.SUCCESS));

        mockMvc.perform(get("/api/payments/order/{orderId}", orderId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderId").value(orderId.toString()));
        verify(paymentService).getPaymentByOrderId(orderId);
    }

    @Test
    void missingPaymentReturns404() throws Exception {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.getPaymentById(paymentId)).thenThrow(new PaymentNotFoundException("Payment not found"));

        mockMvc.perform(get("/api/payments/{paymentId}", paymentId))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Payment not found"));
    }

    @Test
    void malformedUuidReturns400() throws Exception {
        mockMvc.perform(get("/api/payments/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));
        mockMvc.perform(get("/api/payments/order/not-a-uuid"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unexpectedExceptionReturnsSafe500() throws Exception {
        UUID paymentId = UUID.randomUUID();
        when(paymentService.getPaymentById(paymentId)).thenThrow(new RuntimeException("sensitive database detail"));

        mockMvc.perform(get("/api/payments/{paymentId}", paymentId))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }
}
