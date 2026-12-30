package com.project.fintech.repository;

import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BankTransactionRepository
        extends JpaRepository<BankTransaction, Long>, JpaSpecificationExecutor<BankTransaction> {

    /** Loads the accounts in the same query to avoid N+1 selects when mapping to DTOs. */
    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Optional<BankTransaction> findByReference(UUID reference);

    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Optional<BankTransaction> findWithAccountsById(Long id);

    @Override
    @EntityGraph(attributePaths = {"sourceAccount", "destinationAccount"})
    Page<BankTransaction> findAll(Specification<BankTransaction> spec, Pageable pageable);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query("select t from BankTransaction t where t.id = :id")
    Optional<BankTransaction> findByIdForUpdate(@Param("id") Long id);

    // ---- queries used by the risk rules ----

    long countByInitiatedBy_IdAndCreatedAtAfter(Long userId, Instant after);

    long countByInitiatedBy_IdAndStatusAndCreatedAtAfter(Long userId, TransactionStatus status, Instant after);

    long countBySourceAccount_IdAndDestinationAccount_IdAndTypeAndCreatedAtAfter(
            Long sourceAccountId, Long destinationAccountId, TransactionType type, Instant after);

    // ---- recovery job ----

    @Query("select t.id from BankTransaction t where t.status in :statuses and t.updatedAt < :before")
    List<Long> findIdsByStatusInAndUpdatedAtBefore(@Param("statuses") Collection<TransactionStatus> statuses,
                                                   @Param("before") Instant before);
}
