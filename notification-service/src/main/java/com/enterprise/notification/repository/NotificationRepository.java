package com.enterprise.notification.repository;

import java.util.UUID;

import com.enterprise.notification.entity.Notification;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NotificationRepository extends JpaRepository<Notification, UUID> {
    Page<Notification> findByOrderId(UUID orderId, Pageable pageable);
}
