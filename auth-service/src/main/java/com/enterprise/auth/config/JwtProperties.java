package com.enterprise.auth.config;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Positive;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "auth.jwt")
public record JwtProperties(
        String privateKeyBase64,
        String publicKeyBase64,
        @NotBlank String issuer,
        @NotBlank String audience,
        @Positive @Max(86_400) long accessTokenTtlSeconds) {
}
