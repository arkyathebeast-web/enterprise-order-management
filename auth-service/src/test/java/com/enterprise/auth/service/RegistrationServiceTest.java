package com.enterprise.auth.service;

import com.enterprise.auth.dto.RegisterRequest;
import com.enterprise.auth.dto.RegistrationResponse;
import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import com.enterprise.auth.exception.DuplicateUserException;
import com.enterprise.auth.exception.MissingRequiredRoleException;
import com.enterprise.auth.repository.RoleRepository;
import com.enterprise.auth.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.sql.SQLException;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RegistrationServiceTest {

    @Mock
    private UserRepository userRepository;

    @Mock
    private RoleRepository roleRepository;

    private PasswordEncoder passwordEncoder;
    private RegistrationService registrationService;

    @BeforeEach
    void setUp() {
        passwordEncoder = new BCryptPasswordEncoder();
        registrationService = new RegistrationService(userRepository, roleRepository, passwordEncoder);
    }

    @Test
    void registersUserWithHashedPasswordAndCustomerRole() {
        RegisterRequest request = new RegisterRequest("  buyer_1 ", "Buyer@Example.com", "safe-password-123");
        Role customerRole = new Role("CUSTOMER");
        when(userRepository.existsByUsernameIgnoreCase("buyer_1")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("buyer@example.com")).thenReturn(false);
        when(roleRepository.findByName("CUSTOMER")).thenReturn(Optional.of(customerRole));
        when(userRepository.saveAndFlush(any(UserAccount.class))).thenAnswer(invocation -> invocation.getArgument(0));

        RegistrationResponse response = registrationService.register(request);

        ArgumentCaptor<UserAccount> accountCaptor = ArgumentCaptor.forClass(UserAccount.class);
        verify(userRepository).saveAndFlush(accountCaptor.capture());
        UserAccount savedAccount = accountCaptor.getValue();
        assertThat(savedAccount.getPasswordHash()).isNotEqualTo(request.password());
        assertThat(passwordEncoder.matches(request.password(), savedAccount.getPasswordHash())).isTrue();
        assertThat(savedAccount.getRoles()).extracting(Role::getName).containsExactly("CUSTOMER");
        assertThat(response.username()).isEqualTo("buyer_1");
        assertThat(response.email()).isEqualTo("buyer@example.com");
        assertThat(response.roles()).containsExactly("CUSTOMER");
        assertThat(response.createdAt()).isNotNull();
    }

    @Test
    void rejectsDuplicateUsernameRegardlessOfLetterCase() {
        when(userRepository.existsByUsernameIgnoreCase("BUYER_1")).thenReturn(true);

        assertThatThrownBy(() -> registrationService.register(
                new RegisterRequest("BUYER_1", "buyer@example.com", "safe-password-123")))
                .isInstanceOf(DuplicateUserException.class)
                .hasMessage("Username is already in use");

        verify(userRepository, never()).saveAndFlush(any(UserAccount.class));
    }

    @Test
    void rejectsDuplicateEmailRegardlessOfLetterCase() {
        when(userRepository.existsByUsernameIgnoreCase("buyer_1")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("buyer@example.com")).thenReturn(true);

        assertThatThrownBy(() -> registrationService.register(
                new RegisterRequest("buyer_1", "BUYER@EXAMPLE.COM", "safe-password-123")))
                .isInstanceOf(DuplicateUserException.class)
                .hasMessage("Email is already in use");

        verify(userRepository, never()).saveAndFlush(any(UserAccount.class));
    }

    @Test
    void mapsUsernameConstraintViolationToDuplicateUsername() {
        stubSuccessfulPrechecks();
        DataIntegrityViolationException violation = new DataIntegrityViolationException(
                "constraint violation", new SQLException("duplicate key value violates uk_users_username_ci"));
        when(userRepository.saveAndFlush(any(UserAccount.class))).thenThrow(violation);

        assertThatThrownBy(() -> registrationService.register(validRequest()))
                .isInstanceOf(DuplicateUserException.class)
                .hasMessage("Username is already in use");
    }

    @Test
    void mapsEmailConstraintViolationToDuplicateEmail() {
        stubSuccessfulPrechecks();
        DataIntegrityViolationException violation = new DataIntegrityViolationException(
                "constraint violation", new SQLException("duplicate key value violates uk_users_email_ci"));
        when(userRepository.saveAndFlush(any(UserAccount.class))).thenThrow(violation);

        assertThatThrownBy(() -> registrationService.register(validRequest()))
                .isInstanceOf(DuplicateUserException.class)
                .hasMessage("Email is already in use");
    }

    @Test
    void propagatesUnrelatedDataIntegrityViolation() {
        stubSuccessfulPrechecks();
        DataIntegrityViolationException violation = new DataIntegrityViolationException(
                "constraint violation", new SQLException("violates unrelated constraint users_owner_check"));
        when(userRepository.saveAndFlush(any(UserAccount.class))).thenThrow(violation);

        assertThatThrownBy(() -> registrationService.register(validRequest()))
                .isSameAs(violation);
    }

    @Test
    void returnsMissingRoleFailureWhenCustomerRoleIsAbsent() {
        when(userRepository.existsByUsernameIgnoreCase("buyer_1")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("buyer@example.com")).thenReturn(false);
        when(roleRepository.findByName("CUSTOMER")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> registrationService.register(validRequest()))
                .isInstanceOf(MissingRequiredRoleException.class);

        verify(userRepository, never()).saveAndFlush(any(UserAccount.class));
    }

    private void stubSuccessfulPrechecks() {
        when(userRepository.existsByUsernameIgnoreCase("buyer_1")).thenReturn(false);
        when(userRepository.existsByEmailIgnoreCase("buyer@example.com")).thenReturn(false);
        when(roleRepository.findByName("CUSTOMER")).thenReturn(Optional.of(new Role("CUSTOMER")));
    }

    private RegisterRequest validRequest() {
        return new RegisterRequest("buyer_1", "buyer@example.com", "safe-password-123");
    }
}