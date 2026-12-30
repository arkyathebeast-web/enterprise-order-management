package com.enterprise.notification.provider;

import java.util.Map;
import java.util.UUID;

import com.enterprise.notification.config.MockEmailProperties;
import org.junit.jupiter.api.Test;

import org.springframework.boot.context.properties.bind.BindException;
import org.springframework.boot.context.properties.bind.Bindable;
import org.springframework.boot.context.properties.bind.Binder;
import org.springframework.boot.context.properties.source.MapConfigurationPropertySource;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

class MockEmailProviderTest {

    @Test
    void configuredSuccessReturnsMockReference() {
        MockEmailProvider provider = new MockEmailProvider(
                new MockEmailProperties(MockEmailProperties.Outcome.SUCCESS));

        EmailProviderResult result = provider.send(UUID.randomUUID(), "recipient@example.com", "Subject", "Message");

        assertTrue(result.successful());
        assertTrue(result.providerReference().startsWith("MOCK-EMAIL-"));
        assertNull(result.failureReason());
    }

    @Test
    void configuredFailureReturnsSafeFailureReason() {
        MockEmailProvider provider = new MockEmailProvider(
                new MockEmailProperties(MockEmailProperties.Outcome.FAILED));

        EmailProviderResult result = provider.send(UUID.randomUUID(), "recipient@example.com", "Subject", "Message");

        assertFalse(result.successful());
        assertNull(result.providerReference());
        assertEquals("Mock email delivery failed", result.failureReason());
    }

    @Test
    void bindValidSuccessOutcome() {
        MockEmailProperties properties = bindProperties("SUCCESS");

        assertEquals(MockEmailProperties.Outcome.SUCCESS, properties.outcome());
    }

    @Test
    void bindValidFailedOutcome() {
        MockEmailProperties properties = bindProperties("FAILED");

        assertEquals(MockEmailProperties.Outcome.FAILED, properties.outcome());
    }

    @Test
    void bindInvalidOutcomeThrowsException() {
        assertThrows(BindException.class, () -> bindProperties("INVALID"));
    }

    private MockEmailProperties bindProperties(String outcome) {
        MapConfigurationPropertySource source = new MapConfigurationPropertySource(Map.of(
                "notification.mock.email.outcome", outcome));
        Binder binder = new Binder(source);
        return binder.bind("notification.mock.email", Bindable.of(MockEmailProperties.class)).get();
    }
}