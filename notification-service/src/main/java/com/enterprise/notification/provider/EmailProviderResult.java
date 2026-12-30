package com.enterprise.notification.provider;

public record EmailProviderResult(boolean successful, String providerReference, String failureReason) {
}
