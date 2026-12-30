package com.project.fintech.service;

import com.project.fintech.entity.Account;
import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.EntryType;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.entity.TransactionEntry;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.exception.TransactionFailedException;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.TransactionEntryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Moves money. Everything in {@link #execute} happens in ONE database transaction:
 * lock accounts -> check rules -> change balances -> write ledger entries -> mark SUCCESS.
 * If any step throws, the whole thing is rolled back, so money is never half-moved.
 *
 * Concurrency control used here (and why):
 * 1. Pessimistic row locks (SELECT ... FOR UPDATE) on the accounts: the balance check and the update
 *    happen while no one else can touch the row -> no double spending, no lost updates.
 * 2. Locks are always taken in ascending account-id order: A->B and B->A transfers running at the same time
 *    lock in the same order, so they cannot deadlock.
 * 3. The transaction row itself is locked too, so the recovery job cannot fail a transaction that is
 *    being processed at that moment.
 * 4. The database CHECK (balance >= 0) is the last safety net if the code ever had a bug.
 */
@Service
public class LedgerService {

    private final BankTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final TransactionEntryRepository entryRepository;

    public LedgerService(BankTransactionRepository transactionRepository, AccountRepository accountRepository,
                         TransactionEntryRepository entryRepository) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.entryRepository = entryRepository;
    }

    @Transactional
    public TransactionSnapshot execute(Long transactionId) {
        BankTransaction tx = transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));
        if (tx.getStatus() != TransactionStatus.PROCESSING) {
            throw new IllegalStateException("Transaction " + tx.getReference() + " is " + tx.getStatus());
        }

        switch (tx.getType()) {
            case DEPOSIT -> deposit(tx);
            case WITHDRAWAL -> withdraw(tx);
            case TRANSFER -> transfer(tx);
        }
        tx.markSuccess();
        return TransactionSnapshot.of(tx);
    }

    private void deposit(BankTransaction tx) {
        Account account = lockAccount(tx.getDestinationAccount().getId());
        requireActive(account, FailureReason.DESTINATION_ACCOUNT_NOT_ACTIVE);
        requireCurrency(account, tx);
        account.credit(tx.getAmount());
        entryRepository.save(new TransactionEntry(tx, account, EntryType.CREDIT, tx.getAmount(), account.getBalance()));
    }

    private void withdraw(BankTransaction tx) {
        Account account = lockAccount(tx.getSourceAccount().getId());
        requireActive(account, FailureReason.SOURCE_ACCOUNT_NOT_ACTIVE);
        requireCurrency(account, tx);
        account.debit(tx.getAmount()); // throws INSUFFICIENT_FUNDS
        entryRepository.save(new TransactionEntry(tx, account, EntryType.DEBIT, tx.getAmount(), account.getBalance()));
    }

    private void transfer(BankTransaction tx) {
        Long sourceId = tx.getSourceAccount().getId();
        Long destinationId = tx.getDestinationAccount().getId();

        // Deadlock prevention: always lock the lower id first.
        Account first = lockAccount(Math.min(sourceId, destinationId));
        Account second = lockAccount(Math.max(sourceId, destinationId));
        Account source = first.getId().equals(sourceId) ? first : second;
        Account destination = source == first ? second : first;

        requireActive(source, FailureReason.SOURCE_ACCOUNT_NOT_ACTIVE);
        requireActive(destination, FailureReason.DESTINATION_ACCOUNT_NOT_ACTIVE);
        requireCurrency(source, tx);
        if (source.getCurrency() != destination.getCurrency()) {
            throw new TransactionFailedException(FailureReason.CURRENCY_MISMATCH); // no FX conversion in this system
        }

        source.debit(tx.getAmount()); // throws INSUFFICIENT_FUNDS
        destination.credit(tx.getAmount());
        entryRepository.save(new TransactionEntry(tx, source, EntryType.DEBIT, tx.getAmount(), source.getBalance()));
        entryRepository.save(new TransactionEntry(tx, destination, EntryType.CREDIT, tx.getAmount(),
                destination.getBalance()));
    }

    private Account lockAccount(Long id) {
        return accountRepository.findByIdForUpdate(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id " + id));
    }

    private static void requireActive(Account account, FailureReason reason) {
        if (!account.isActive()) {
            throw new TransactionFailedException(reason);
        }
    }

    private static void requireCurrency(Account account, BankTransaction tx) {
        if (account.getCurrency() != tx.getCurrency()) {
            throw new TransactionFailedException(FailureReason.CURRENCY_MISMATCH);
        }
    }
}
