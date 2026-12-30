package com.project.fintech.mapper;

import com.project.fintech.dto.account.AccountResponse;
import com.project.fintech.dto.admin.AuditLogResponse;
import com.project.fintech.dto.admin.FraudAlertResponse;
import com.project.fintech.dto.notification.NotificationResponse;
import com.project.fintech.dto.transaction.TransactionResponse;
import com.project.fintech.dto.user.UserResponse;
import com.project.fintech.entity.Account;
import com.project.fintech.entity.AuditLog;
import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.FraudAlert;
import com.project.fintech.entity.Notification;
import com.project.fintech.entity.User;
import com.project.fintech.service.TransactionSnapshot;

import java.util.stream.Collectors;

/**
 * Entity -> DTO conversion in one place. Written by hand (no MapStruct) so every mapping is visible.
 * Must be called inside a DB transaction when lazy associations are touched.
 */
public final class DtoMapper {

    private DtoMapper() {
    }

    public static UserResponse toResponse(User u) {
        return new UserResponse(u.getId(), u.getEmail(), u.getFullName(), u.getPhone(), u.isEnabled(),
                u.getRoles().stream().map(r -> r.getName().name()).collect(Collectors.toSet()),
                u.getCreatedAt());
    }

    public static AccountResponse toResponse(Account a) {
        return new AccountResponse(a.getId(), a.getAccountNumber(), a.getUser().getId(), a.getType(),
                a.getCurrency(), a.getBalance(), a.getStatus(), a.getCreatedAt());
    }

    public static TransactionResponse toResponse(BankTransaction t) {
        return TransactionSnapshot.of(t).toResponse();
    }

    public static FraudAlertResponse toResponse(FraudAlert f) {
        return new FraudAlertResponse(f.getId(), f.getTransaction().getReference(), f.getUserId(), f.getRuleCode(),
                f.getSeverity(), f.getDetails(), f.getStatus(), f.getReviewedBy(), f.getReviewedAt(), f.getCreatedAt());
    }

    public static AuditLogResponse toResponse(AuditLog a) {
        return new AuditLogResponse(a.getId(), a.getActorUserId(), a.getActorEmail(), a.getAction(),
                a.getEntityType(), a.getEntityId(), a.getDetails(), a.getIpAddress(), a.getCorrelationId(),
                a.getCreatedAt());
    }

    public static NotificationResponse toResponse(Notification n) {
        return new NotificationResponse(n.getId(), n.getChannel(), n.getTitle(), n.getMessage(), n.isRead(),
                n.getCreatedAt());
    }
}
