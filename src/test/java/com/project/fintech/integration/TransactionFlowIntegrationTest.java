package com.project.fintech.integration;

import com.fasterxml.jackson.databind.JsonNode;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.repository.AuditLogRepository;
import com.project.fintech.repository.FraudAlertRepository;
import com.project.fintech.repository.NotificationRepository;
import com.project.fintech.repository.TransactionEntryRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;

import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.awaitility.Awaitility.await;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class TransactionFlowIntegrationTest extends IntegrationTestBase {

    @Autowired
    TransactionEntryRepository entryRepository;
    @Autowired
    NotificationRepository notificationRepository;
    @Autowired
    AuditLogRepository auditLogRepository;
    @Autowired
    FraudAlertRepository fraudAlertRepository;

    private MvcResult transfer(TestUser from, long sourceId, String destNumber, String amount) throws Exception {
        return mockMvc.perform(post("/api/v1/transactions/transfer").header("Authorization", from.bearer())
                .header("Idempotency-Key", UUID.randomUUID().toString())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"sourceAccountId\":" + sourceId + ",\"destinationAccountNumber\":\"" + destNumber
                        + "\",\"amount\":" + amount + "}")).andReturn();
    }

    @Test
    void depositTransferAndHistory_keepBalancesAndLedgerConsistent() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        JsonNode a = createAccount(alice, "INR");
        JsonNode b = createAccount(bob, "INR");
        long aId = a.get("id").asLong();
        long bId = b.get("id").asLong();

        assertThat(deposit(alice, aId, "1000.00").getResponse().getStatus()).isEqualTo(201);

        MvcResult ok = transfer(alice, aId, b.get("accountNumber").asText(), "300.00");
        assertThat(ok.getResponse().getStatus()).isEqualTo(201);
        assertThat(json(ok).get("data").get("status").asText()).isEqualTo("SUCCESS");

        assertThat(balance(alice, aId)).isEqualTo("700");
        assertThat(balance(bob, bId)).isEqualTo("300");
        // Double-entry ledger agrees with the stored balances.
        assertThat(entryRepository.ledgerBalance(aId)).isEqualByComparingTo("700");
        assertThat(entryRepository.ledgerBalance(bId)).isEqualByComparingTo("300");

        mockMvc.perform(get("/api/v1/transactions?type=TRANSFER").header("Authorization", bob.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.totalElements").value(1))
                .andExpect(jsonPath("$.data.content[0].amount").value(300.00));

        // Asynchronous consumers (Kafka) eventually create notifications and audit entries.
        await().atMost(Duration.ofSeconds(30)).untilAsserted(() -> {
            assertThat(notificationRepository.countByUserId(bob.id())).isPositive();
            assertThat(auditLogRepository.countByAction(AuditAction.TRANSFER)).isPositive();
        });
    }

    @Test
    void insufficientFunds_isRecordedAsFailed_andNoMoneyMoves() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        long aId = createAccount(alice, "INR").get("id").asLong();
        JsonNode b = createAccount(bob, "INR");
        deposit(alice, aId, "100.00");

        MvcResult failed = transfer(alice, aId, b.get("accountNumber").asText(), "100.01");
        assertThat(failed.getResponse().getStatus()).isEqualTo(422);
        JsonNode data = json(failed).get("data");
        assertThat(data.get("status").asText()).isEqualTo("FAILED");
        assertThat(data.get("failureReason").asText()).isEqualTo("INSUFFICIENT_FUNDS");

        assertThat(balance(alice, aId)).isEqualTo("100");
        assertThat(balance(bob, b.get("id").asLong())).isEqualTo("0");

        // The failed transaction can still be looked up by its id.
        mockMvc.perform(get("/api/v1/transactions/" + data.get("transactionId").asText())
                        .header("Authorization", alice.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.status").value("FAILED"));
    }

    @Test
    void currencyMismatch_fails() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        long aId = createAccount(alice, "INR").get("id").asLong();
        JsonNode usd = createAccount(bob, "USD");
        deposit(alice, aId, "100.00");

        MvcResult failed = transfer(alice, aId, usd.get("accountNumber").asText(), "10.00");
        assertThat(json(failed).get("data").get("failureReason").asText()).isEqualTo("CURRENCY_MISMATCH");
    }

    @Test
    void frozenAccount_cannotSend() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        long aId = createAccount(alice, "INR").get("id").asLong();
        JsonNode b = createAccount(bob, "INR");
        deposit(alice, aId, "100.00");

        TestUser admin = login("admin@test.local", "Admin@Test123");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/admin/accounts/" + aId + "/status").header("Authorization", admin.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{\"status\":\"FROZEN\",\"reason\":\"test\"}"))
                .andExpect(status().isOk());

        MvcResult failed = transfer(alice, aId, b.get("accountNumber").asText(), "10.00");
        assertThat(json(failed).get("data").get("failureReason").asText()).isEqualTo("SOURCE_ACCOUNT_NOT_ACTIVE");
    }

    @Test
    void someoneElsesAccount_is404() throws Exception {
        TestUser alice = newUser();
        TestUser mallory = newUser();
        long aId = createAccount(alice, "INR").get("id").asLong();
        mockMvc.perform(get("/api/v1/accounts/" + aId).header("Authorization", mallory.bearer()))
                .andExpect(status().isNotFound());
        assertThat(deposit(mallory, aId, "10.00").getResponse().getStatus()).isEqualTo(404);
    }

    @Test
    void largeTransfer_raisesRiskAlert() throws Exception {
        TestUser alice = newUser();
        TestUser bob = newUser();
        long aId = createAccount(alice, "INR").get("id").asLong();
        JsonNode b = createAccount(bob, "INR");
        deposit(alice, aId, "300000.00");

        MvcResult ok = transfer(alice, aId, b.get("accountNumber").asText(), "250000.00");
        UUID reference = UUID.fromString(json(ok).get("data").get("transactionId").asText());

        await().atMost(Duration.ofSeconds(30)).untilAsserted(() ->
                assertThat(fraudAlertRepository.findAll().stream()
                        .anyMatch(f -> f.getRuleCode().equals("LARGE_AMOUNT")
                                && f.getUserId().equals(alice.id()))).isTrue());
        assertThat(reference).isNotNull();
    }
}
