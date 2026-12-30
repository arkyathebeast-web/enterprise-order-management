package com.enterprise.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

import com.enterprise.payment.config.MockPaymentProperties;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MockPaymentProviderTest {

    @Test
    void configuredSuccessReturnsMockReference() {
        MockPaymentProvider provider = new MockPaymentProvider(
                new MockPaymentProperties(MockPaymentProperties.Outcome.SUCCESS));

        PaymentProviderResult result = provider.process(UUID.randomUUID(), new BigDecimal("1.00"));

        assertTrue(result.successful());
        assertTrue(result.providerReference().startsWith("MOCK-"));
        assertNull(result.failureReason());
    }

    @Test
    void configuredFailureReturnsSafeFailureReason() {
        MockPaymentProvider provider = new MockPaymentProvider(
                new MockPaymentProperties(MockPaymentProperties.Outcome.FAILED));

        PaymentProviderResult result = provider.process(UUID.randomUUID(), new BigDecimal("1.00"));

        assertEquals(false, result.successful());
        assertNull(result.providerReference());
        assertEquals("Mock payment processing failed", result.failureReason());
    }
}
