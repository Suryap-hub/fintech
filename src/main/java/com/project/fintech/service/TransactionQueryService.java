package com.project.fintech.service;

import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.dto.transaction.TransactionFilter;
import com.project.fintech.dto.transaction.TransactionResponse;
import com.project.fintech.entity.BankTransaction;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.BankTransactionRepository;
import com.project.fintech.repository.Specs;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

/** Read side: transaction history with filtering, sorting and pagination. */
@Service
@Transactional(readOnly = true)
public class TransactionQueryService {

    private final BankTransactionRepository transactionRepository;
    private final AccountRepository accountRepository;

    public TransactionQueryService(BankTransactionRepository transactionRepository,
                                   AccountRepository accountRepository) {
        this.transactionRepository = transactionRepository;
        this.accountRepository = accountRepository;
    }

    /** Transactions touching any of the user's accounts (optionally one specific account). */
    public PageResponse<TransactionResponse> history(Long userId, TransactionFilter filter, Pageable pageable) {
        List<Long> myAccountIds = accountRepository.findIdsByUserId(userId);
        List<Long> scope = myAccountIds;
        if (filter.accountId() != null) {
            if (!myAccountIds.contains(filter.accountId())) {
                throw new ResourceNotFoundException("Account not found with id " + filter.accountId());
            }
            scope = List.of(filter.accountId());
        }
        Specification<BankTransaction> spec = Specification.allOf(Specs.involvesAnyAccount(scope), common(filter));
        return PageResponse.of(transactionRepository.findAll(spec, pageable), DtoMapper::toResponse);
    }

    public TransactionResponse get(Long userId, boolean isAdmin, UUID reference) {
        BankTransaction tx = transactionRepository.findByReference(reference)
                .orElseThrow(() -> new ResourceNotFoundException("Transaction not found"));
        if (!isAdmin && !involvesUser(tx, userId)) {
            throw new ResourceNotFoundException("Transaction not found");
        }
        return DtoMapper.toResponse(tx);
    }

    /** Admin view across all users. */
    public PageResponse<TransactionResponse> search(TransactionFilter filter, Pageable pageable) {
        Specification<BankTransaction> spec = common(filter);
        if (filter.accountId() != null) {
            spec = Specification.allOf(spec, Specs.involvesAnyAccount(List.of(filter.accountId())));
        }
        return PageResponse.of(transactionRepository.findAll(spec, pageable), DtoMapper::toResponse);
    }

    private static Specification<BankTransaction> common(TransactionFilter f) {
        return Specification.allOf(Specs.equal("status", f.status()), Specs.equal("type", f.type()),
                Specs.createdFrom(f.from()), Specs.createdTo(f.to()));
    }

    private static boolean involvesUser(BankTransaction tx, Long userId) {
        return (tx.getSourceAccount() != null && tx.getSourceAccount().getUser().getId().equals(userId))
                || (tx.getDestinationAccount() != null && tx.getDestinationAccount().getUser().getId().equals(userId));
    }
}
