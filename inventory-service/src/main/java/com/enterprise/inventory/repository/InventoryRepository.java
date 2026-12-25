package com.enterprise.inventory.repository;

import java.util.Optional;
import java.util.UUID;

import com.enterprise.inventory.entity.Inventory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface InventoryRepository extends JpaRepository<Inventory, UUID> {
    Optional<Inventory> findByProductId(UUID productId);
    boolean existsByProductId(UUID productId);
    Page<Inventory> findAll(Pageable pageable);
}
