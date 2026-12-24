package com.enterprise.auth.controller;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

import com.enterprise.auth.config.SecurityConfiguration;
import com.enterprise.auth.dto.RegisterRequest;
import com.enterprise.auth.dto.RegistrationResponse;
import com.enterprise.auth.exception.GlobalExceptionHandler;
import com.enterprise.auth.exception.MissingRequiredRoleException;
import com.enterprise.auth.service.LoginUserDetailsService;
import com.enterprise.auth.service.RegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = RegistrationController.class,
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfiguration.class, GlobalExceptionHandler.class})
class RegistrationControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private RegistrationService registrationService;

    @MockitoBean
    private LoginUserDetailsService loginUserDetailsService;

    @Test
    void returnsCreatedResponseWithoutPasswordFields() throws Exception {
        RegistrationResponse response = new RegistrationResponse(UUID.randomUUID(), "buyer_1",
                "buyer@example.com", Set.of("CUSTOMER"), Instant.parse("2026-01-01T00:00:00Z"));
        when(registrationService.register(any(RegisterRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"buyer_1","email":"buyer@example.com","password":"safe-password-123","roles":["ADMIN"]}
                                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.username").value("buyer_1"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password_hash").doesNotExist());
    }

    @Test
    void rejectsInvalidRegistrationWithoutCallingService() throws Exception {
        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"x","email":"not-an-email","password":"short"}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.username").exists())
                .andExpect(jsonPath("$.validationErrors.email").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());

        verify(registrationService, never()).register(any(RegisterRequest.class));
    }

    @Test
    void registrationEndpointDoesNotRequireAuthentication() throws Exception {
        RegistrationResponse response = new RegistrationResponse(UUID.randomUUID(), "buyer_1",
                "buyer@example.com", Set.of("CUSTOMER"), Instant.parse("2026-01-01T00:00:00Z"));
        when(registrationService.register(any(RegisterRequest.class))).thenReturn(response);

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"buyer_1","email":"buyer@example.com","password":"safe-password-123"}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void otherProtectedEndpointsRequireAuthenticationWithoutBasicOrFormRedirect() throws Exception {
        mockMvc.perform(get("/api/auth/protected"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("WWW-Authenticate"))
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void missingCustomerRoleReturnsSafeServerError() throws Exception {
        when(registrationService.register(any(RegisterRequest.class)))
                .thenThrow(new MissingRequiredRoleException("CUSTOMER"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"buyer_1","email":"buyer@example.com","password":"safe-password-123"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Registration is temporarily unavailable"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("CUSTOMER"))))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void unrelatedDatabaseIntegrityFailureReturnsSafeServerError() throws Exception {
        when(registrationService.register(any(RegisterRequest.class)))
                .thenThrow(new DataIntegrityViolationException("internal constraint details"));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"buyer_1","email":"buyer@example.com","password":"safe-password-123"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("Unable to process registration"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("constraint"))));
    }
}