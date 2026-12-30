package com.enterprise.order.provider;

import java.util.Optional;
import java.util.UUID;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

@Component
@Profile("development")
public class UnavailableProductInformationProvider implements ProductInformationProvider {

    @Override
    public Optional<ProductInformation> resolve(UUID productId) {
        // Intentionally no real or simulated product catalog and no invented prices.
        return Optional.empty();
    }
}