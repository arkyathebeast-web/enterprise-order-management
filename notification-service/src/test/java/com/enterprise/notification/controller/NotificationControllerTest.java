package com.enterprise.notification.controller;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import com.enterprise.notification.dto.NotificationResponse;
import com.enterprise.notification.entity.NotificationStatus;
import com.enterprise.notification.exception.GlobalExceptionHandler;
import com.enterprise.notification.exception.NotificationNotFoundException;
import com.enterprise.notification.service.NotificationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class NotificationControllerTest {

    private NotificationService notificationService;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        notificationService = mock(NotificationService.class);
        mockMvc = MockMvcBuilders.standaloneSetup(new NotificationController(notificationService))
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void successfulPostReturnsCreated() throws Exception {
        UUID orderId = UUID.randomUUID();
        UUID notificationId = UUID.randomUUID();
        Instant now = Instant.now();
        when(notificationService.createNotification(any())).thenReturn(new NotificationResponse(
                notificationId, orderId, "customer@example.com", "Subject", "Message",
                NotificationStatus.SENT, "MOCK-EMAIL-123", null, now, now, 1L));

        mockMvc.perform(post("/api/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"orderId\":\"" + orderId + "\",\"recipient\":\"customer@example.com\",\"subject\":\"Subject\",\"message\":\"Message\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(notificationId.toString()))
                .andExpect(jsonPath("$.status").value("SENT"));
    }

    @Test
    void paginatedOrderLookupUsesDeterministicSorting() {
        UUID orderId = UUID.randomUUID();
        Page<NotificationResponse> emptyPage = new PageImpl<>(List.of());
        when(notificationService.getNotificationsByOrderId(eq(orderId), any(Pageable.class)))
                .thenReturn(emptyPage);

        NotificationController controller = new NotificationController(notificationService);
        controller.getNotificationsByOrderId(orderId, 1, 10);

        ArgumentCaptor<Pageable> pageableCaptor = ArgumentCaptor.forClass(Pageable.class);
        verify(notificationService).getNotificationsByOrderId(eq(orderId), pageableCaptor.capture());
        Pageable pageable = pageableCaptor.getValue();
        assertEquals(1, pageable.getPageNumber());
        assertEquals(10, pageable.getPageSize());
        assertEquals("createdAt", pageable.getSort().getOrderFor("createdAt").getProperty());
        assertEquals(org.springframework.data.domain.Sort.Direction.DESC,
                pageable.getSort().getOrderFor("createdAt").getDirection());
        assertEquals("id", pageable.getSort().getOrderFor("id").getProperty());
        assertEquals(org.springframework.data.domain.Sort.Direction.DESC,
                pageable.getSort().getOrderFor("id").getDirection());
    }

    @Test
    void malformedUuidReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/notifications/not-a-uuid"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid request parameter"));
    }

    @Test
    void missingNotificationReturnsNotFound() throws Exception {
        UUID id = UUID.randomUUID();
        when(notificationService.getNotificationById(id)).thenThrow(new NotificationNotFoundException("Notification not found"));

        mockMvc.perform(get("/api/notifications/{id}", id))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Notification not found"));
    }

    @Test
    void invalidRecipientReturnsValidationError() throws Exception {
        String body = "{\"orderId\":\"" + UUID.randomUUID() + "\",\"recipient\":\"bad\",\"subject\":\"Subject\",\"message\":\"Message\"}";

        mockMvc.perform(post("/api/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request validation failed"))
                .andExpect(jsonPath("$.validationErrors.recipient").exists());
    }

    @Test
    void oversizedRecipientAndMessageReturnValidationErrors() throws Exception {
        String recipient = "a".repeat(245) + "@example.com";
        String message = "x".repeat(5001);
        String body = "{\"orderId\":\"" + UUID.randomUUID() + "\",\"recipient\":\"" + recipient
                + "\",\"subject\":\"Subject\",\"message\":\"" + message + "\"}";

        mockMvc.perform(post("/api/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.recipient").exists())
                .andExpect(jsonPath("$.validationErrors.message").exists());
    }

    @Test
    void missingSubjectAndMessageReturnValidationErrors() throws Exception {
        String body = "{\"orderId\":\"" + UUID.randomUUID() + "\",\"recipient\":\"customer@example.com\",\"subject\":\" \",\"message\":\" \"}";

        mockMvc.perform(post("/api/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.subject").exists())
                .andExpect(jsonPath("$.validationErrors.message").exists());
    }

    @Test
    void malformedRequestBodyReturnsBadRequest() throws Exception {
        mockMvc.perform(post("/api/notifications")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Request body is missing or malformed"));
    }

    @Test
    void oversizedPageSizeReturnsBadRequest() throws Exception {
        mockMvc.perform(get("/api/notifications/order/{orderId}?size=101", UUID.randomUUID()))
                .andExpect(status().isBadRequest());
    }

    @Test
    void negativePageAndZeroSizeReturnBadRequest() throws Exception {
        UUID orderId = UUID.randomUUID();
        mockMvc.perform(get("/api/notifications/order/{orderId}?page=-1", orderId))
                .andExpect(status().isBadRequest());
        mockMvc.perform(get("/api/notifications/order/{orderId}?size=0", orderId))
                .andExpect(status().isBadRequest());
    }
}