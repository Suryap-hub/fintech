package com.project.fintech.repository;

import com.project.fintech.entity.Notification;
import com.project.fintech.entity.NotificationChannel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface NotificationRepository extends JpaRepository<Notification, Long> {

    Page<Notification> findByUserId(Long userId, Pageable pageable);

    Page<Notification> findByUserIdAndReadFalse(Long userId, Pageable pageable);

    long countByUserIdAndReadFalse(Long userId);

    long countByUserId(Long userId);

    Optional<Notification> findByIdAndUserId(Long id, Long userId);

    boolean existsByEventIdAndUserIdAndChannel(UUID eventId, Long userId, NotificationChannel channel);
}
