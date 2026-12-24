package com.enterprise.auth.service;

import com.enterprise.auth.dto.LoginRequest;
import com.enterprise.auth.dto.LoginResponse;
import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class LoginServiceTest {

    @Mock
    private AuthenticationManager authenticationManager;

    @Mock
    private Authentication authentication;

    @Mock
    private JwtTokenService jwtTokenService;

    @Test
    void authenticatesWithSpringAuthenticationManagerAndReturnsSafeFields() {
        LoginService loginService = new LoginService(authenticationManager, jwtTokenService);
        LoginUserDetails principal = new LoginUserDetails(
                new UserAccount("arkya", "arkya@example.com", "bcrypt-hash", new Role("CUSTOMER")));
        when(jwtTokenService.generateAccessToken(principal)).thenReturn(new AccessToken("signed.jwt.value", 900));
        when(authenticationManager.authenticate(org.mockito.ArgumentMatchers.any(Authentication.class)))
                .thenReturn(authentication);
        when(authentication.getPrincipal()).thenReturn(principal);

        LoginResponse response = loginService.login(new LoginRequest("arkya", "MyPassword123"));

        ArgumentCaptor<Authentication> requestCaptor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(requestCaptor.capture());
        assertThat(requestCaptor.getValue()).isInstanceOf(UsernamePasswordAuthenticationToken.class);
        assertThat(requestCaptor.getValue().getPrincipal()).isEqualTo("arkya");
        assertThat(requestCaptor.getValue().getCredentials()).isEqualTo("MyPassword123");
        assertThat(response.userId()).isEqualTo(principal.getUserId());
        assertThat(response.username()).isEqualTo("arkya");
        assertThat(response.email()).isEqualTo("arkya@example.com");
        assertThat(response.roles()).containsExactly("CUSTOMER");
        assertThat(response.accessToken()).isEqualTo("signed.jwt.value");
        assertThat(response.tokenType()).isEqualTo("Bearer");
        assertThat(response.expiresIn()).isEqualTo(900);
        assertThat(response.message()).isEqualTo("Login successful");
        verify(jwtTokenService).generateAccessToken(principal);
    }

    @Test
    void trimsLeadingAndTrailingWhitespaceFromUsernameBeforeAuthentication() {
        LoginService loginService = new LoginService(authenticationManager, jwtTokenService);
        LoginUserDetails principal = new LoginUserDetails(
                new UserAccount("arkya", "arkya@example.com", "bcrypt-hash", new Role("CUSTOMER")));
        when(jwtTokenService.generateAccessToken(principal)).thenReturn(new AccessToken("signed.jwt.value", 900));
        when(authenticationManager.authenticate(org.mockito.ArgumentMatchers.any(Authentication.class)))
                .thenReturn(authentication);
        when(authentication.getPrincipal()).thenReturn(principal);

        loginService.login(new LoginRequest("  arkya  ", "MyPassword123"));

        ArgumentCaptor<Authentication> requestCaptor = ArgumentCaptor.forClass(Authentication.class);
        verify(authenticationManager).authenticate(requestCaptor.capture());
        assertThat(requestCaptor.getValue().getPrincipal()).isEqualTo("arkya");
    }

    @Test
    void doesNotGenerateTokenWhenAuthenticationFails() {
        LoginService loginService = new LoginService(authenticationManager, jwtTokenService);
        when(authenticationManager.authenticate(org.mockito.ArgumentMatchers.any(Authentication.class)))
                .thenThrow(new BadCredentialsException("bad credentials"));

        org.assertj.core.api.Assertions.assertThatThrownBy(
                () -> loginService.login(new LoginRequest("arkya", "incorrect")))
                .isInstanceOf(BadCredentialsException.class);

        verifyNoInteractions(jwtTokenService);
    }
}