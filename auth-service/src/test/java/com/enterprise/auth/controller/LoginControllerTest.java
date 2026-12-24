package com.enterprise.auth.controller;

import java.time.Instant;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.enterprise.auth.config.SecurityConfiguration;
import com.enterprise.auth.dto.LoginRequest;
import com.enterprise.auth.dto.LoginResponse;
import com.enterprise.auth.dto.RegisterRequest;
import com.enterprise.auth.dto.RegistrationResponse;
import com.enterprise.auth.exception.GlobalExceptionHandler;
import com.enterprise.auth.service.LoginService;
import com.enterprise.auth.service.LoginUserDetailsService;
import com.enterprise.auth.service.RegistrationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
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

@WebMvcTest(controllers = {LoginController.class, RegistrationController.class},
        excludeAutoConfiguration = UserDetailsServiceAutoConfiguration.class)
@Import({SecurityConfiguration.class, GlobalExceptionHandler.class})
class LoginControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private LoginService loginService;

    @MockitoBean
    private RegistrationService registrationService;

    @MockitoBean
    private LoginUserDetailsService loginUserDetailsService;

    @Test
    void returnsSafeUserProfileForSuccessfulLogin() throws Exception {
        UUID userId = UUID.randomUUID();
        when(loginService.login(any(LoginRequest.class))).thenReturn(new LoginResponse(userId, "arkya",
                "arkya@example.com", List.of("CUSTOMER"), "test.jwt.token", "Bearer", 900,
                "Login successful"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"MyPassword123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value(userId.toString()))
                .andExpect(jsonPath("$.username").value("arkya"))
                .andExpect(jsonPath("$.email").value("arkya@example.com"))
                .andExpect(jsonPath("$.roles[0]").value("CUSTOMER"))
                .andExpect(jsonPath("$.message").value("Login successful"))
                .andExpect(jsonPath("$.password").doesNotExist())
                .andExpect(jsonPath("$.passwordHash").doesNotExist())
                .andExpect(jsonPath("$.password_hash").doesNotExist());
    }

    @Test
    void invalidPasswordReturnsGenericUnauthorizedResponse() throws Exception {
        when(loginService.login(any(LoginRequest.class))).thenThrow(new BadCredentialsException("bad password"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"wrong-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password."))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void unknownUsernameUsesSameGenericUnauthorizedResponse() throws Exception {
        when(loginService.login(any(LoginRequest.class)))
                .thenThrow(new UsernameNotFoundException("database user lookup detail"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"unknown-user","password":"any-password"}
                                """))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid username or password."))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("unknown"))))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }

    @Test
    void loginRequiresUsernameAndPassword() throws Exception {
        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":" ","password":""}
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.validationErrors.username").exists())
                .andExpect(jsonPath("$.validationErrors.password").exists());

        verify(loginService, never()).login(any(LoginRequest.class));
    }

    @Test
    void loginEndpointIsPublicAndStateless() throws Exception {
        when(loginService.login(any(LoginRequest.class))).thenReturn(new LoginResponse(UUID.randomUUID(), "arkya",
                "arkya@example.com", List.of("CUSTOMER"), "test.jwt.token", "Bearer", 900,
                "Login successful"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"MyPassword123"}
                                """))
                .andExpect(status().isOk())
                .andExpect(header().doesNotExist("Set-Cookie"))
                .andExpect(header().doesNotExist("JSESSIONID"));
    }

    @Test
    void registrationRemainsPublic() throws Exception {
        when(registrationService.register(any(RegisterRequest.class))).thenReturn(new RegistrationResponse(
                UUID.randomUUID(), "buyer_1", "buyer@example.com", Set.of("CUSTOMER"), Instant.now()));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"buyer_1","email":"buyer@example.com","password":"safe-password-123"}
                                """))
                .andExpect(status().isCreated());
    }

    @Test
    void allOtherEndpointsRemainProtectedWithoutBasicOrFormLogin() throws Exception {
        mockMvc.perform(get("/api/auth/protected"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist("WWW-Authenticate"))
                .andExpect(header().doesNotExist("Location"));
    }

    @Test
    void unexpectedExceptionReturnsSafeInternalServerError() throws Exception {
        when(loginService.login(any(LoginRequest.class)))
                .thenThrow(new RuntimeException("postgres password=secret; internal SQL details"));

        mockMvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"arkya","password":"MyPassword123"}
                                """))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.message").value("An unexpected error occurred"))
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.not(
                        org.hamcrest.Matchers.containsString("postgres"))))
                .andExpect(jsonPath("$.stackTrace").doesNotExist());
    }
}