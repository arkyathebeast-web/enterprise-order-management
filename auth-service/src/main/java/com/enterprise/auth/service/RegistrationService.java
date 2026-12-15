package com.enterprise.auth.service;

import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

import com.enterprise.auth.dto.RegisterRequest;
import com.enterprise.auth.dto.RegistrationResponse;
import com.enterprise.auth.entity.Role;
import com.enterprise.auth.entity.UserAccount;
import com.enterprise.auth.exception.DuplicateUserException;
import com.enterprise.auth.exception.MissingRequiredRoleException;
import com.enterprise.auth.repository.RoleRepository;
import com.enterprise.auth.repository.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class RegistrationService {

    private static final Logger LOGGER = LoggerFactory.getLogger(RegistrationService.class);
    private static final String CUSTOMER_ROLE = "CUSTOMER";

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;

    public RegistrationService(UserRepository userRepository, RoleRepository roleRepository,
            PasswordEncoder passwordEncoder) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
    }

    @Transactional
    public RegistrationResponse register(RegisterRequest request) {
        String username = request.username().trim();
        String email = request.email().trim().toLowerCase(Locale.ROOT);

        if (userRepository.existsByUsernameIgnoreCase(username)) {
            throw new DuplicateUserException("Username is already in use");
        }
        if (userRepository.existsByEmailIgnoreCase(email)) {
            throw new DuplicateUserException("Email is already in use");
        }

        Role customerRole = roleRepository.findByName(CUSTOMER_ROLE)
                .orElseThrow(() -> new MissingRequiredRoleException(CUSTOMER_ROLE));
        UserAccount user = new UserAccount(username, email, passwordEncoder.encode(request.password()), customerRole);

        try {
            UserAccount savedUser = userRepository.saveAndFlush(user);
            LOGGER.info("Registration completed for account id {}", savedUser.getId());
            return toResponse(savedUser);
        } catch (DataIntegrityViolationException exception) {
            if (isConstraintViolation(exception, "uk_users_username_ci", "uk_users_username", "users_username_key")) {
                throw new DuplicateUserException("Username is already in use");
            }
            if (isConstraintViolation(exception, "uk_users_email_ci", "uk_users_email", "users_email_key")) {
                throw new DuplicateUserException("Email is already in use");
            }
            throw exception;
        }
    }

    private boolean isConstraintViolation(DataIntegrityViolationException exception, String... constraintNames) {
        Throwable current = exception;
        while (current != null) {
            String message = current.getMessage();
            if (message != null) {
                String normalizedMessage = message.toLowerCase(Locale.ROOT);
                for (String constraintName : constraintNames) {
                    if (normalizedMessage.contains(constraintName.toLowerCase(Locale.ROOT))) {
                        return true;
                    }
                }
            }
            current = current.getCause();
        }
        return false;
    }

    private RegistrationResponse toResponse(UserAccount user) {
        Set<String> roleNames = user.getRoles().stream()
                .map(Role::getName)
                .collect(Collectors.toUnmodifiableSet());
        return new RegistrationResponse(user.getId(), user.getUsername(), user.getEmail(), roleNames,
                user.getCreatedAt());
    }
}