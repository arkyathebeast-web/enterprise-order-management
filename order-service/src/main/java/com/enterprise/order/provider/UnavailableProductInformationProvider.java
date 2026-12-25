package com.enterprise.order.provider;

import java.util.Optional;
import java.util.UUID;

import org.springframework.stereotype.Component;

@Component
public class UnavailableProductInformationProvider implements ProductInformationProvider {

    @Override
    public Optional<ProductInformation> resolve(UUID productId) {
        // Intentionally no real or simulated product catalog and no invented prices.
        return Optional.empty();
    }
}
