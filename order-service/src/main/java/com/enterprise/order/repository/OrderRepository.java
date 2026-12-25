package com.enterprise.order.repository;

import java.util.UUID;

import com.enterprise.order.entity.Order;
import org.springframework.data.jpa.repository.JpaRepository;

public interface OrderRepository extends JpaRepository<Order, UUID> {
}
