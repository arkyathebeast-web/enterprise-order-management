package com.enterprise.notification.provider;

import java.util.UUID;

import com.enterprise.notification.config.MockEmailProperties;
import org.springframework.stereotype.Component;

@Component
public class MockEmailProvider implements EmailProvider {

    private final MockEmailProperties properties;

    public MockEmailProvider(MockEmailProperties properties) {
        this.properties = properties;
    }

    @Override
    public EmailProviderResult send(UUID orderId, String recipient, String subject, String message) {
        if (properties.outcome() == MockEmailProperties.Outcome.FAILED) {
            return new EmailProviderResult(false, null, "Mock email delivery failed");
        }
        return new EmailProviderResult(true, "MOCK-EMAIL-" + UUID.randomUUID(), null);
    }
}
