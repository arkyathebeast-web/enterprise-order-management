package com.enterprise.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

import com.enterprise.payment.config.MockPaymentProperties;
import org.springframework.stereotype.Component;

@Component
public class MockPaymentProvider implements PaymentProvider {

    private final MockPaymentProperties properties;

    public MockPaymentProvider(MockPaymentProperties properties) {
        this.properties = properties;
    }

    @Override
    public PaymentProviderResult process(UUID orderId, BigDecimal amount) {
        if (properties.outcome() == MockPaymentProperties.Outcome.FAILED) {
            return new PaymentProviderResult(false, null, "Mock payment processing failed");
        }
        return new PaymentProviderResult(true, "MOCK-" + UUID.randomUUID(), null);
    }
}
