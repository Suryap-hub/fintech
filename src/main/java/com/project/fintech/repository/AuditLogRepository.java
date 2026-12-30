package com.project.fintech.repository;

import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.AuditLog;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;

import java.util.UUID;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long>, JpaSpecificationExecutor<AuditLog> {

    boolean existsByEventId(UUID eventId);

    long countByAction(AuditAction action);
}
