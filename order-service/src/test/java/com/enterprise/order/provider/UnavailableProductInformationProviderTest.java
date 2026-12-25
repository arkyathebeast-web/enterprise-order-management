package com.enterprise.order.provider;

import java.util.UUID;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class UnavailableProductInformationProviderTest {

    @Test
    void developmentProviderDoesNotInventProductInformationOrPrices() {
        var provider = new UnavailableProductInformationProvider();

        assertTrue(provider.resolve(UUID.randomUUID()).isEmpty());
    }
}
