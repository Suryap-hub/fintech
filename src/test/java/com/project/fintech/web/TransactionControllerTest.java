package com.project.fintech.web;

import com.project.fintech.controller.TransactionController;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.entity.TransactionStatus;
import com.project.fintech.entity.TransactionType;
import com.project.fintech.service.IdempotencyService;
import com.project.fintech.service.TransactionQueryService;
import com.project.fintech.service.TransactionService;
import com.project.fintech.service.TransactionSnapshot;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static com.project.fintech.web.ControllerTestSupport.USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(TransactionController.class)
class TransactionControllerTest {

    private static final String BODY =
            "{\"sourceAccountId\":1,\"destinationAccountNumber\":\"FT1000000001\",\"amount\":500.00}";

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    TransactionService transactionService;

    @MockitoBean
    TransactionQueryService queryService;

    private static TransactionSnapshot tx(TransactionStatus status, String reason) {
        return new TransactionSnapshot(3L, UUID.randomUUID(), TransactionType.TRANSFER, status, 1L, "FT1000000000", 5L,
                2L, "FT1000000001", 6L, new BigDecimal("500.00"), CurrencyCode.INR, null, reason, 5L,
                Instant.now(), Instant.now());
    }

    @Test
    void transfer_withoutIdempotencyKey_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/transfer").with(user(USER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Idempotency-Key header is required"));
    }

    @Test
    void transfer_success_returns201() throws Exception {
        when(transactionService.transfer(eq(5L), eq("key-12345678"), any()))
                .thenReturn(new IdempotencyService.IdempotentResult(tx(TransactionStatus.SUCCESS, null), false));

        mockMvc.perform(post("/api/v1/transactions/transfer").with(user(USER)).with(csrf())
                        .header("Idempotency-Key", "key-12345678")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isCreated())
                .andExpect(header().string("Idempotent-Replayed", "false"))
                .andExpect(jsonPath("$.data.status").value("SUCCESS"));
    }

    @Test
    void transfer_insufficientFunds_returns422WithFailedTransaction() throws Exception {
        when(transactionService.transfer(eq(5L), eq("key-12345678"), any())).thenReturn(
                new IdempotencyService.IdempotentResult(tx(TransactionStatus.FAILED, "INSUFFICIENT_FUNDS"), true));

        mockMvc.perform(post("/api/v1/transactions/transfer").with(user(USER)).with(csrf())
                        .header("Idempotency-Key", "key-12345678")
                        .contentType(MediaType.APPLICATION_JSON).content(BODY))
                .andExpect(status().isUnprocessableEntity())
                .andExpect(header().string("Idempotent-Replayed", "true"))
                .andExpect(jsonPath("$.message").value("Transaction failed: Insufficient funds"))
                .andExpect(jsonPath("$.data.failureReason").value("INSUFFICIENT_FUNDS"));
    }

    @Test
    void transfer_invalidBody_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/transactions/transfer").with(user(USER)).with(csrf())
                        .header("Idempotency-Key", "key-12345678")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"sourceAccountId\":1,\"destinationAccountNumber\":\"XYZ\",\"amount\":-5.123}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data.destinationAccountNumber").exists())
                .andExpect(jsonPath("$.data.amount").exists());
    }
}
