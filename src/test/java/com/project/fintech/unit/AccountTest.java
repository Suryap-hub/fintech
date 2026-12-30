package com.project.fintech.unit;

import com.project.fintech.entity.Account;
import com.project.fintech.entity.AccountType;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.exception.TransactionFailedException;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class AccountTest {

    private Account newAccount() {
        return new Account("FT1000000000", null, AccountType.SAVINGS, CurrencyCode.INR);
    }

    @Test
    void newAccount_isActiveWithZeroBalance() {
        Account account = newAccount();
        assertThat(account.isActive()).isTrue();
        assertThat(account.getBalance()).isEqualByComparingTo("0");
    }

    @Test
    void credit_thenDebit_updatesBalance() {
        Account account = newAccount();
        account.credit(new BigDecimal("1000.00"));
        account.debit(new BigDecimal("250.50"));
        assertThat(account.getBalance()).isEqualByComparingTo("749.50");
    }

    @Test
    void debit_moreThanBalance_failsWithInsufficientFunds_andBalanceUnchanged() {
        Account account = newAccount();
        account.credit(new BigDecimal("100.00"));
        assertThatThrownBy(() -> account.debit(new BigDecimal("100.01")))
                .isInstanceOf(TransactionFailedException.class)
                .extracting(e -> ((TransactionFailedException) e).getReason())
                .isEqualTo(FailureReason.INSUFFICIENT_FUNDS);
        assertThat(account.getBalance()).isEqualByComparingTo("100.00");
    }

    @Test
    void nonPositiveAmounts_areRejected() {
        Account account = newAccount();
        assertThatThrownBy(() -> account.credit(BigDecimal.ZERO)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> account.debit(new BigDecimal("-1"))).isInstanceOf(IllegalArgumentException.class);
    }
}
