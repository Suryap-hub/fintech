package com.project.fintech.repository;

import com.project.fintech.entity.Account;
import com.project.fintech.entity.AccountStatus;
import jakarta.persistence.LockModeType;
import jakarta.persistence.QueryHint;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.jpa.repository.QueryHints;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface AccountRepository extends JpaRepository<Account, Long>, JpaSpecificationExecutor<Account> {

    Optional<Account> findByIdAndUser_Id(Long id, Long userId);

    Page<Account> findByUser_Id(Long userId, Pageable pageable);

    long countByUser_IdAndStatusNot(Long userId, AccountStatus status);

    @Query("select a.id from Account a where a.user.id = :userId")
    List<Long> findIdsByUserId(@Param("userId") Long userId);

    @Query("select a.id from Account a where a.accountNumber = :accountNumber")
    Optional<Long> findIdByAccountNumber(@Param("accountNumber") String accountNumber);

    /**
     * SELECT ... FOR UPDATE: locks the row until the surrounding DB transaction ends, so no other
     * transaction can read-then-write the same balance concurrently. The timeout stops a request
     * from waiting forever behind a stuck lock.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @QueryHints(@QueryHint(name = "jakarta.persistence.lock.timeout", value = "5000"))
    @Query("select a from Account a where a.id = :id")
    Optional<Account> findByIdForUpdate(@Param("id") Long id);

    /** Next value of the account number sequence (unique across all app instances). */
    @Query(value = "select nextval('account_number_seq')", nativeQuery = true)
    Long nextAccountNumber();
}
