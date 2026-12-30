package com.project.fintech.audit;

import com.project.fintech.config.RequestContext;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.AuditLog;
import com.project.fintech.repository.AuditLogRepository;
import com.project.fintech.security.UserPrincipal;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Writes the audit trail. Synchronous actions (login, admin changes) are recorded here directly and in the
 * SAME database transaction as the change, so a change can never exist without its audit entry.
 * Money movements are audited asynchronously from Kafka events (see AuditEventConsumer).
 */
@Service
public class AuditService {

    private final AuditLogRepository repository;

    public AuditService(AuditLogRepository repository) {
        this.repository = repository;
    }

    /** Actor = the currently authenticated user. */
    @Transactional
    public void record(AuditAction action, String entityType, Object entityId, String details) {
        Long actorId = null;
        String actorEmail = null;
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof UserPrincipal user) {
            actorId = user.getId();
            actorEmail = user.getEmail();
        }
        recordFor(actorId, actorEmail, action, entityType, entityId, details);
    }

    /** Explicit actor (e.g. login, where nobody is authenticated yet). */
    @Transactional
    public void recordFor(Long actorId, String actorEmail, AuditAction action, String entityType,
                          Object entityId, String details) {
        repository.save(new AuditLog(actorId, actorEmail, action, entityType,
                entityId == null ? null : entityId.toString(), truncate(details),
                RequestContext.clientIp(), RequestContext.correlationId(), null));
    }

    /** From a Kafka event: event id makes it idempotent (a redelivered event is ignored). */
    @Transactional
    public void recordFromEvent(UUID eventId, Long actorId, AuditAction action, String entityType,
                                String entityId, String details, String correlationId) {
        if (repository.existsByEventId(eventId)) {
            return;
        }
        repository.save(new AuditLog(actorId, null, action, entityType, entityId, truncate(details),
                null, correlationId, eventId));
    }

    private static String truncate(String s) {
        return s == null || s.length() <= 1000 ? s : s.substring(0, 1000);
    }
}
