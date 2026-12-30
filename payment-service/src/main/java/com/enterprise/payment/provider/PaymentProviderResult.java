package com.enterprise.payment.provider;

public record PaymentProviderResult(boolean successful, String providerReference, String failureReason) {
}
