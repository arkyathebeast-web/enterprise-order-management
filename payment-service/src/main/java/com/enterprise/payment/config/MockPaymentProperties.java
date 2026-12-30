package com.enterprise.payment.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "payment.mock")
public record MockPaymentProperties(Outcome outcome) {

    public enum Outcome {
        SUCCESS,
        FAILED
    }

    public MockPaymentProperties {
        if (outcome == null) {
            outcome = Outcome.SUCCESS;
        }
    }
}
