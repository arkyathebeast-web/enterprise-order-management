package com.enterprise.notification.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "notification.mock.email")
public record MockEmailProperties(Outcome outcome) {

    public enum Outcome {
        SUCCESS,
        FAILED
    }

    public MockEmailProperties {
        if (outcome == null) {
            outcome = Outcome.SUCCESS;
        }
    }
}
