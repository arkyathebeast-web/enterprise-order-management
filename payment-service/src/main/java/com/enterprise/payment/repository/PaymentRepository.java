package com.enterprise.payment.repository;

import java.util.Optional;
import java.util.UUID;

import com.enterprise.payment.entity.Payment;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PaymentRepository extends JpaRepository<Payment, UUID> {
    boolean existsByOrderId(UUID orderId);
    Optional<Payment> findByOrderId(UUID orderId);
}
