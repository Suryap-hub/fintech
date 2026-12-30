package com.project.fintech.repository;

import com.project.fintech.entity.TransactionEntry;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.util.List;

public interface TransactionEntryRepository extends JpaRepository<TransactionEntry, Long> {

    List<TransactionEntry> findByTransaction_IdOrderByIdAsc(Long transactionId);

    /** Ledger balance = credits - debits. Must always equal accounts.balance (checked in tests). */
    @Query("""
            select coalesce(sum(case when e.entryType = com.project.fintech.entity.EntryType.CREDIT
                                     then e.amount else -e.amount end), 0)
            from TransactionEntry e where e.account.id = :accountId
            """)
    BigDecimal ledgerBalance(@Param("accountId") Long accountId);
}
