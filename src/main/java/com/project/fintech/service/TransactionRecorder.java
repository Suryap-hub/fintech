package com.project.fintech.service;

import com.project.fintech.entity.Account;
import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.UserRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

/**
 * Status changes of a transaction, each in its OWN short database transaction, so every state
 * (PENDING, PROCESSING, FAILED) is committed and visible even if a later step fails or the app crashes.
 */
@Service
public class TransactionRecorder {

    private final BankTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;
    private final UserRepository userRepository;

    public TransactionRecorder(BankTransactionRepository transactionRepository, AccountRepository accountRepository,
                               UserRepository userRepository) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
    }

    @Transactional
    public TransactionSnapshot createPending(TransactionType type, Long sourceAccountId, Long destinationAccountId,
                                            BigDecimal amount, CurrencyCode currency, String description,
                                            Long initiatedByUserId) {
        Account source = sourceAccountId == null ? null : findAccount(sourceAccountId);
        Account destination = destinationAccountId == null ? null : findAccount(destinationAccountId);
        BankTransaction tx = new BankTransaction(type, source, destination, amount, currency, description,
                userRepository.getReferenceById(initiatedByUserId));
        return TransactionSnapshot.of(transactionRepository.save(tx));
    }

    @Transactional
    public TransactionSnapshot markProcessing(Long transactionId) {
        BankTransaction tx = lock(transactionId);
        tx.markProcessing();
        return TransactionSnapshot.of(tx);
    }

    /** Safe to call twice: an already finished transaction is returned unchanged. */
    @Transactional
    public TransactionSnapshot markFailed(Long transactionId, FailureReason reason) {
        BankTransaction tx = lock(transactionId);
        if (!tx.getStatus().isTerminal()) {
            tx.markFailed(reason);
        }
        return TransactionSnapshot.of(tx);
    }

    private BankTransaction lock(Long transactionId) {
        return transactionRepository.findByIdForUpdate(transactionId)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));
    }

    private Account findAccount(Long id) {
        return accountRepository.findById(id)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id " + id));
    }
}
