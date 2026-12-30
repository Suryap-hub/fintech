package com.project.fintech.service;

import com.project.fintech.dto.admin.AuditLogResponse;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.AuditLog;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.repository.AuditLogRepository;
import com.project.fintech.repository.Specs;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AuditQueryService {

    private final AuditLogRepository repository;

    public AuditQueryService(AuditLogRepository repository) {
        this.repository = repository;
    }

    @Transactional(readOnly = true)
    public PageResponse<AuditLogResponse> search(AuditAction action, Long actorUserId, Instant from, Instant to,
                                                 Pageable pageable) {
        Specification<AuditLog> spec = Specification.allOf(Specs.equal("action", action), Specs.auditActor(actorUserId),
                Specs.createdFrom(from), Specs.createdTo(to));
        return PageResponse.of(repository.findAll(spec, pageable), DtoMapper::toResponse);
    }
}
