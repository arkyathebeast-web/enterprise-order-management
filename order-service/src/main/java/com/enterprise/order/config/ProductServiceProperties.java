package com.enterprise.order.config;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.Duration;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.convert.DurationUnit;
import org.springframework.validation.annotation.Validated;

import java.time.temporal.ChronoUnit;

@Validated
@ConfigurationProperties(prefix = "product-service")
public record ProductServiceProperties(
        @NotBlank String baseUrl,
        @DurationUnit(ChronoUnit.MILLIS) Duration connectTimeout,
        @DurationUnit(ChronoUnit.MILLIS) Duration readTimeout) {

    public ProductServiceProperties {
        if (baseUrl == null) {
            baseUrl = "http://localhost:8082";
        }
        if (connectTimeout == null) {
            connectTimeout = Duration.ofMillis(5000);
        }
        if (readTimeout == null) {
            readTimeout = Duration.ofMillis(5000);
        }
    }

    @AssertTrue(message = "baseUrl must be a syntactically valid HTTP or HTTPS URL")
    public boolean isValidBaseUrl() {
        if (baseUrl == null || baseUrl.isBlank()) {
            return false;
        }
        try {
            URI uri = new URI(baseUrl);
            String scheme = uri.getScheme();
            return uri.isAbsolute()
                    && ("http".equalsIgnoreCase(scheme) || "https".equalsIgnoreCase(scheme))
                    && uri.getRawAuthority() != null
                    && uri.getHost() != null;
        } catch (URISyntaxException exception) {
            return false;
        }
    }

    @AssertTrue(message = "connectTimeout must be strictly positive")
    public boolean isValidConnectTimeout() {
        return connectTimeout != null && !connectTimeout.isZero() && !connectTimeout.isNegative();
    }

    @AssertTrue(message = "readTimeout must be strictly positive")
    public boolean isValidReadTimeout() {
        return readTimeout != null && !readTimeout.isZero() && !readTimeout.isNegative();
    }
}