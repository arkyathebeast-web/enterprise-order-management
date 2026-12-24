package com.enterprise.auth.dto;

import java.util.List;
import java.util.UUID;

public record LoginResponse(
        UUID userId,
        String username,
        String email,
        List<String> roles,
        String message) {
}
