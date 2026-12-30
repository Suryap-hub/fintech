package com.project.fintech.unit;

import com.project.fintech.entity.BankTransaction;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class BankTransactionStateTest {

    private BankTransaction newTx() {
        return new BankTransaction(TransactionType.DEPOSIT, null, null, new BigDecimal("10.00"),
                CurrencyCode.INR, null, null);
    }

    @Test
    void happyPath_pendingProcessingSuccess() {
        BankTransaction tx = newTx();
        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.PENDING);
        assertThat(tx.getReference()).isNotNull();
        tx.markProcessing();
        tx.markSuccess();
        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.SUCCESS);
        assertThat(tx.getCompletedAt()).isNotNull();
    }

    @Test
    void failure_recordsReason() {
        BankTransaction tx = newTx();
        tx.markProcessing();
        tx.markFailed(FailureReason.INSUFFICIENT_FUNDS);
        assertThat(tx.getStatus()).isEqualTo(TransactionStatus.FAILED);
        assertThat(tx.getFailureReason()).isEqualTo("INSUFFICIENT_FUNDS");
    }

    @Test
    void illegalTransitions_areRejected() {
        BankTransaction tx = newTx();
        assertThatThrownBy(tx::markSuccess).isInstanceOf(IllegalStateException.class); // PENDING -> SUCCESS skipped PROCESSING
        tx.markProcessing();
        tx.markSuccess();
        assertThatThrownBy(() -> tx.markFailed(FailureReason.SYSTEM_ERROR)).isInstanceOf(IllegalStateException.class);
        assertThatThrownBy(tx::markProcessing).isInstanceOf(IllegalStateException.class);
    }
}
