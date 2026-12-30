package com.project.fintech.service;

import com.project.fintech.audit.AuditService;
import com.project.fintech.dto.admin.FraudAlertResponse;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.AlertStatus;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.FraudAlert;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.repository.FraudAlertRepository;
import com.project.fintech.repository.Specs;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class FraudAlertService {

    private final FraudAlertRepository repository;
    private final AuditService auditService;

    public FraudAlertService(FraudAlertRepository repository, AuditService auditService) {
        this.repository = repository;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public PageResponse<FraudAlertResponse> search(AlertStatus status, AlertSeverity severity, Long userId,
                                                   Pageable pageable) {
        Specification<FraudAlert> spec = Specification.allOf(Specs.equal("status", status),
                Specs.equal("severity", severity), Specs.alertUser(userId));
        return PageResponse.of(repository.findAll(spec, pageable), DtoMapper::toResponse);
    }

    @Transactional
    public FraudAlertResponse review(Long adminId, Long alertId, AlertStatus newStatus) {
        if (newStatus == AlertStatus.OPEN) {
            throw new BusinessRuleException("status must be REVIEWED or DISMISSED");
        }
        FraudAlert alert = repository.findById(alertId)
                .orElseThrow(() -> new ResourceNotFoundException("Fraud alert not found with id " + alertId));
        alert.review(newStatus, adminId);
        auditService.record(AuditAction.FRAUD_ALERT_REVIEWED, "FRAUD_ALERT", alertId, "status=" + newStatus);
        return DtoMapper.toResponse(alert);
    }
}
