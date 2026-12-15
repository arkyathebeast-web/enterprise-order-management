package com.enterprise.auth.dto;

import java.time.Instant;
import java.util.Set;
import java.util.UUID;

public record RegistrationResponse(
        UUID id,
        String username,
        String email,
        Set<String> roles,
        Instant createdAt) {
}
