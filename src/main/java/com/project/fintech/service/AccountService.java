package com.project.fintech.service;

import com.project.fintech.audit.AuditService;
import com.project.fintech.config.AccountProperties;
import com.project.fintech.dto.account.AccountResponse;
import com.project.fintech.dto.account.BalanceResponse;
import com.project.fintech.dto.account.CreateAccountRequest;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.entity.Account;
import com.project.fintech.entity.AccountStatus;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.User;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.Specs;
import com.project.fintech.repository.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;

@Service
public class AccountService {

    private final AccountRepository accountRepository;
    private final UserRepository userRepository;
    private final AccountProperties properties;
    private final AuditService auditService;

    public AccountService(AccountRepository accountRepository, UserRepository userRepository,
                          AccountProperties properties, AuditService auditService) {
        this.accountRepository = accountRepository;
        this.userRepository = userRepository;
        this.properties = properties;
        this.auditService = auditService;
    }

    @Transactional
    public AccountResponse createAccount(Long userId, CreateAccountRequest request) {
        long openAccounts = accountRepository.countByUser_IdAndStatusNot(userId, AccountStatus.CLOSED);
        if (openAccounts >= properties.maxPerUser()) {
            throw new BusinessRuleException("A user can have at most " + properties.maxPerUser() + " open accounts");
        }
        User owner = userRepository.getReferenceById(userId);
        String accountNumber = "FT" + accountRepository.nextAccountNumber();
        Account account = accountRepository.save(new Account(accountNumber, owner, request.type(), request.currency()));
        auditService.record(AuditAction.ACCOUNT_CREATED, "ACCOUNT", account.getId(),
                "type=" + request.type() + ", currency=" + request.currency() + ", number=" + accountNumber);
        return DtoMapper.toResponse(account);
    }

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> getMyAccounts(Long userId, Pageable pageable) {
        return PageResponse.of(accountRepository.findByUser_Id(userId, pageable), DtoMapper::toResponse);
    }

    @Transactional(readOnly = true)
    public AccountResponse getAccount(Long userId, Long accountId) {
        return DtoMapper.toResponse(findOwned(userId, accountId));
    }

    @Transactional(readOnly = true)
    public BalanceResponse getBalance(Long userId, Long accountId) {
        Account account = findOwned(userId, accountId);
        return new BalanceResponse(account.getAccountNumber(), account.getBalance(), account.getCurrency(), Instant.now());
    }

    /** A customer may close their own account, but only when it is empty. */
    @Transactional
    public AccountResponse closeAccount(Long userId, Long accountId) {
        findOwned(userId, accountId); // ownership check first (404 for other users' accounts)
        return changeStatus(accountId, AccountStatus.CLOSED, "Closed by account owner");
    }

    // ---------------- admin ----------------

    @Transactional(readOnly = true)
    public PageResponse<AccountResponse> search(AccountStatus status, Long ownerId, Pageable pageable) {
        Specification<Account> spec = Specification.allOf(Specs.equal("status", status), Specs.accountOwner(ownerId));
        return PageResponse.of(accountRepository.findAll(spec, pageable), DtoMapper::toResponse);
    }

    /**
     * Locks the row (same lock the ledger uses), so a status change cannot interleave with a transfer
     * that is moving money on this account.
     */
    @Transactional
    public AccountResponse changeStatus(Long accountId, AccountStatus newStatus, String reason) {
        Account account = accountRepository.findByIdForUpdate(accountId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id " + accountId));
        AccountStatus old = account.getStatus();
        if (old == newStatus) {
            return DtoMapper.toResponse(account);
        }
        if (old == AccountStatus.CLOSED) {
            throw new BusinessRuleException("A closed account cannot be reopened");
        }
        if (newStatus == AccountStatus.CLOSED && account.getBalance().signum() != 0) {
            throw new BusinessRuleException("Only an account with zero balance can be closed");
        }
        account.setStatus(newStatus);
        auditService.record(AuditAction.ACCOUNT_STATUS_CHANGED, "ACCOUNT", accountId,
                old + " -> " + newStatus + (reason == null ? "" : " (" + reason + ")"));
        return DtoMapper.toResponse(account);
    }

    private Account findOwned(Long userId, Long accountId) {
        // Another user's account gives the same 404 as a missing one: callers cannot probe which IDs exist.
        return accountRepository.findByIdAndUser_Id(accountId, userId)
                .orElseThrow(() -> new ResourceNotFoundException("Account not found with id " + accountId));
    }
}
