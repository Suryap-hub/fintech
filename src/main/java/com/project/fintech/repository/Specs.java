package com.project.fintech.repository;

import com.project.fintech.entity.Account;
import com.project.fintech.entity.AuditLog;
import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.FraudAlert;
import com.project.fintech.entity.User;
import jakarta.persistence.criteria.Join;
import jakarta.persistence.criteria.JoinType;
import org.springframework.data.jpa.domain.Specification;

import java.time.Instant;
import java.util.Collection;
import java.util.Locale;

/**
 * Small, composable filters for list endpoints. Each method returns null when the filter
 * is not used, and Specification.where(...).and(null) simply ignores it.
 */
public final class Specs {

    private Specs() {
    }

    // ---------- generic ----------

    public static <T> Specification<T> equal(String attribute, Object value) {
        return value == null ? null : (root, q, cb) -> cb.equal(root.get(attribute), value);
    }

    public static <T> Specification<T> createdFrom(Instant from) {
        return from == null ? null : (root, q, cb) -> cb.greaterThanOrEqualTo(root.get("createdAt"), from);
    }

    public static <T> Specification<T> createdTo(Instant to) {
        return to == null ? null : (root, q, cb) -> cb.lessThan(root.get("createdAt"), to);
    }

    // ---------- transactions ----------

    /** Transactions where the source OR destination is one of the given accounts (LEFT joins keep deposits/withdrawals). */
    public static Specification<BankTransaction> involvesAnyAccount(Collection<Long> accountIds) {
        if (accountIds == null) {
            return null;
        }
        return (root, q, cb) -> {
            if (accountIds.isEmpty()) {
                return cb.disjunction(); // user without accounts -> no rows
            }
            Join<BankTransaction, Account> source = root.join("sourceAccount", JoinType.LEFT);
            Join<BankTransaction, Account> destination = root.join("destinationAccount", JoinType.LEFT);
            return cb.or(source.get("id").in(accountIds), destination.get("id").in(accountIds));
        };
    }

    // ---------- users ----------

    public static Specification<User> emailContains(String text) {
        if (text == null || text.isBlank()) {
            return null;
        }
        String pattern = "%" + text.trim().toLowerCase(Locale.ROOT) + "%";
        return (root, q, cb) -> cb.like(root.get("email"), pattern);
    }

    // ---------- accounts ----------

    public static Specification<Account> accountOwner(Long userId) {
        return userId == null ? null : (root, q, cb) -> cb.equal(root.get("user").get("id"), userId);
    }

    // ---------- fraud alerts / audit ----------

    public static Specification<FraudAlert> alertUser(Long userId) {
        return equal("userId", userId);
    }

    public static Specification<AuditLog> auditActor(Long userId) {
        return equal("actorUserId", userId);
    }
}
