package com.project.fintech.service;

import com.project.fintech.repository.AccountRepository;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;

/**
 * Account number -> account id lookup, cached in Redis.
 *
 * Caching decision: this mapping NEVER changes after an account is created, so the cache can never
 * be stale, and it is read on every transfer. Balances are deliberately NOT cached: they change on every
 * transaction and a stale balance is a correctness bug in a payment system.
 */
@Service
public class AccountLookupService {

    public static final String CACHE = "account-id-by-number";

    private final AccountRepository accountRepository;

    public AccountLookupService(AccountRepository accountRepository) {
        this.accountRepository = accountRepository;
    }

    /** Returns null when not found ("unless" stops null results from being cached). */
    @Cacheable(cacheNames = CACHE, key = "#accountNumber", unless = "#result == null")
    public Long findAccountId(String accountNumber) {
        return accountRepository.findIdByAccountNumber(accountNumber).orElse(null);
    }
}
