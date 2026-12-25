package com.enterprise.order.provider;

import java.util.Optional;
import java.util.UUID;

public interface ProductInformationProvider {
    Optional<ProductInformation> resolve(UUID productId);
}
