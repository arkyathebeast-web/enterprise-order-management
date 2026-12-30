package com.enterprise.payment.provider;

import java.math.BigDecimal;
import java.util.UUID;

public interface PaymentProvider {
    PaymentProviderResult process(UUID orderId, BigDecimal amount);
}
