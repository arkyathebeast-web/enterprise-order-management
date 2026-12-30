package com.enterprise.order.config;

import java.time.Duration;
import java.util.Map;
import java.util.Set;

import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ProductServicePropertiesTest {

    private static Validator validator;

    @BeforeAll
    static void createValidator() {
        validator = Validation.buildDefaultValidatorFactory().getValidator();
    }

    @Test
    void defaultConfigurationValues() {
        ProductServiceProperties properties = new ProductServiceProperties(null, null, null);

        assertEquals("http://localhost:8082", properties.baseUrl());
        assertEquals(Duration.ofMillis(5000), properties.connectTimeout());
        assertEquals(Duration.ofMillis(5000), properties.readTimeout());
        assertTrue(validator.validate(properties).isEmpty());
    }

    @Test
    void validCustomConfiguration() {
        ProductServiceProperties properties = new ProductServiceProperties(
                "https://product.example.com:8443", Duration.ofMillis(750), Duration.ofMillis(1250));

        assertTrue(validator.validate(properties).isEmpty());
    }

    @Test
    void zeroConnectTimeoutIsRejected() {
        assertViolation(new ProductServiceProperties(
                "http://localhost:8082", Duration.ZERO, Duration.ofMillis(5000)), "connectTimeout");
    }

    @Test
    void negativeConnectTimeoutIsRejected() {
        assertViolation(new ProductServiceProperties(
                "http://localhost:8082", Duration.ofMillis(-1), Duration.ofMillis(5000)), "connectTimeout");
    }

    @Test
    void zeroReadTimeoutIsRejected() {
        assertViolation(new ProductServiceProperties(
                "http://localhost:8082", Duration.ofMillis(5000), Duration.ZERO), "readTimeout");
    }

    @Test
    void negativeReadTimeoutIsRejected() {
        assertViolation(new ProductServiceProperties(
                "http://localhost:8082", Duration.ofMillis(5000), Duration.ofMillis(-1)), "readTimeout");
    }

    @Test
    void invalidBaseUrlIsRejected() {
        assertViolation(new ProductServiceProperties(
                "not-a-url", Duration.ofMillis(5000), Duration.ofMillis(5000)), "baseUrl");
    }

    @Test
    void blankBaseUrlIsRejected() {
        assertViolation(new ProductServiceProperties(
                "  ", Duration.ofMillis(5000), Duration.ofMillis(5000)), "baseUrl");
    }

    @Test
    void unsupportedUrlSchemeIsRejected() {
        assertViolation(new ProductServiceProperties(
                "ftp://localhost:8082", Duration.ofMillis(5000), Duration.ofMillis(5000)), "baseUrl");
    }

    @Test
    void malformedDurationIsRejected() {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "product-service.base-url", "http://localhost:8082",
                "product-service.connect-timeout", "not-a-duration",
                "product-service.read-timeout", "5000"));
        Binder binder = new Binder(source);

        assertThrows(org.springframework.boot.context.properties.bind.BindException.class,
                () -> binder.bind("product-service", Bindable.of(ProductServiceProperties.class)).get());
    }

    private void assertViolation(ProductServiceProperties properties, String propertyName) {
        Set<ConstraintViolation<ProductServiceProperties>> violations = validator.validate(properties);
        assertFalse(violations.isEmpty());
        assertTrue(violations.stream().anyMatch(v -> {
            String path = v.getPropertyPath().toString().toLowerCase(java.util.Locale.ROOT);
            String name = propertyName.toLowerCase(java.util.Locale.ROOT);
            return path.equals(name) || path.contains(name);
        }));
    }
}