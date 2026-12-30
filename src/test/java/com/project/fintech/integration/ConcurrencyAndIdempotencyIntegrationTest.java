package com.project.fintech.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.fintech.dto.transaction.TransferRequest;
import com.project.fintech.dto.transaction.WithdrawalRequest;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.repository.AccountRepository;
import com.project.fintech.repository.TransactionEntryRepository;
import com.project.fintech.service.IdempotencyService;
import com.project.fintech.service.TransactionService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * The most important tests of the project: they fire many requests AT THE SAME TIME
 * against a real PostgreSQL and prove that no money is created or lost.
 */
class ConcurrencyAndIdempotencyIntegrationTest extends IntegrationTestBase {

    @Autowired
    TransactionService transactionService;
    @Autowired
    AccountRepository accountRepository;
    @Autowired
    TransactionEntryRepository entryRepository;

    /** Runs all tasks at the same instant (a latch releases every thread together). */
    private <T> List<T> runConcurrently(List<Callable<T>> tasks) throws Exception {
        ExecutorService pool = Executors.newFixedThreadPool(tasks.size());
        CountDownLatch start = new CountDownLatch(1);
        List<Future<T>> futures = new ArrayList<>();
        for (Callable<T> task : tasks) {
            futures.add(pool.submit(() -> {
                start.await();
                return task.call();
            }));
        }
        start.countDown();
        List<T> results = new ArrayList<>();
        for (Future<T> f : futures) {
            results.add(f.get());
        }
        pool.shutdown();
        return results;
    }

    @Test
    void parallelWithdrawals_neverOverdraw() throws Exception {
        TestUser user = newUser();
        long accountId = createAccount(user, "INR").get("id").asLong();
        deposit(user, accountId, "500.00");

        // 10 withdrawals of 100 at the same moment from a balance of 500: exactly 5 may succeed.
        List<Callable<TransactionStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> transactionService.withdraw(user.id(), UUID.randomUUID().toString(),
                    new WithdrawalRequest(accountId, new BigDecimal("100.00"), "parallel")).transaction().status());
        }
        List<TransactionStatus> results = runConcurrently(tasks);

        assertThat(results).filteredOn(s -> s == TransactionStatus.SUCCESS).hasSize(5);
        assertThat(results).filteredOn(s -> s == TransactionStatus.FAILED).hasSize(5);
        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance()).isEqualByComparingTo("0");
        assertThat(entryRepository.ledgerBalance(accountId)).isEqualByComparingTo("0");
    }

    @Test
    void opposingTransfers_doNotDeadlock_andMoneyIsConserved() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        JsonNode a = createAccount(alice, "INR");
        JsonNode b = createAccount(bob, "INR");
        long aId = a.get("id").asLong();
        long bId = b.get("id").asLong();
        deposit(alice, aId, "1000.00");
        deposit(bob, bId, "1000.00");

        // A->B and B->A at the same time: without ordered locking this is the classic deadlock.
        List<Callable<TransactionStatus>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> transactionService.transfer(alice.id(), UUID.randomUUID().toString(),
                    new TransferRequest(aId, b.get("accountNumber").asText(), new BigDecimal("10.00"), null))
                    .transaction().status());
            tasks.add(() -> transactionService.transfer(bob.id(), UUID.randomUUID().toString(),
                    new TransferRequest(bId, a.get("accountNumber").asText(), new BigDecimal("15.00"), null))
                    .transaction().status());
        }
        List<TransactionStatus> results = runConcurrently(tasks);

        assertThat(results).containsOnly(TransactionStatus.SUCCESS);
        BigDecimal balanceA = accountRepository.findById(aId).orElseThrow().getBalance();
        BigDecimal balanceB = accountRepository.findById(bId).orElseThrow().getBalance();
        assertThat(balanceA).isEqualByComparingTo("1050.00"); // 1000 - 10*10 + 10*15
        assertThat(balanceB).isEqualByComparingTo("950.00");
        assertThat(balanceA.add(balanceB)).isEqualByComparingTo("2000.00");
    }

    @Test
    void sameIdempotencyKeyTwice_movesMoneyOnce_andReplaysResult() throws Exception {
        TestUser user = newUser();
        long accountId = createAccount(user, "INR").get("id").asLong();
        String key = UUID.randomUUID().toString();
        String body = "{\"accountId\":" + accountId + ",\"amount\":250.00}";

        MvcResult first = mockMvc.perform(post("/api/v1/transactions/deposit").header("Authorization", user.bearer())
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andReturn();
        MvcResult second = mockMvc.perform(post("/api/v1/transactions/deposit").header("Authorization", user.bearer())
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andReturn();

        assertThat(json(second).get("data").get("transactionId").asText())
                .isEqualTo(json(first).get("data").get("transactionId").asText());
        assertThat(balance(user, accountId)).isEqualTo("250");
    }

    @Test
    void sameKeyWithDifferentBody_isRejected() throws Exception {
        TestUser user = newUser();
        long accountId = createAccount(user, "INR").get("id").asLong();
        String key = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/transactions/deposit").header("Authorization", user.bearer())
                .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                .content("{\"accountId\":" + accountId + ",\"amount\":10.00}")).andExpect(status().isCreated());

        mockMvc.perform(post("/api/v1/transactions/deposit").header("Authorization", user.bearer())
                        .header("Idempotency-Key", key).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"accountId\":" + accountId + ",\"amount\":99.00}"))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(jsonPath("$.message").value("Idempotency-Key was already used with a different request"));
    }

    @Test
    void sameKeySentConcurrently_createsExactlyOneTransaction() throws Exception {
        TestUser user = newUser();
        long accountId = createAccount(user, "INR").get("id").asLong();
        String key = UUID.randomUUID().toString();

        List<Callable<String>> tasks = new ArrayList<>();
        for (int i = 0; i < 10; i++) {
            tasks.add(() -> {
                try {
                    IdempotencyService.IdempotentResult r = transactionService.deposit(user.id(), key,
                            new com.project.fintech.dto.transaction.DepositRequest(accountId, new BigDecimal("40.00"), null));
                    return r.transaction().reference().toString();
                } catch (RuntimeException e) {
                    return "REJECTED:" + e.getClass().getSimpleName(); // 409 "already being processed"
                }
            });
        }
        List<String> results = runConcurrently(tasks);

        assertThat(results.stream().filter(r -> !r.startsWith("REJECTED")).distinct()).hasSize(1);
        assertThat(accountRepository.findById(accountId).orElseThrow().getBalance()).isEqualByComparingTo("40.00");
    }
}
