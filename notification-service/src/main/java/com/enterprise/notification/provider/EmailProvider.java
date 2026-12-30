package com.enterprise.notification.provider;

import java.util.UUID;

public interface EmailProvider {
    EmailProviderResult send(UUID orderId, String recipient, String subject, String message);
}
