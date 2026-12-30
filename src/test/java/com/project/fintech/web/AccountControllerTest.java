package com.project.fintech.web;

import com.project.fintech.controller.AccountController;
import com.project.fintech.dto.account.AccountResponse;
import com.project.fintech.entity.AccountStatus;
import com.project.fintech.entity.AccountType;
import com.project.fintech.entity.CurrencyCode;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.service.AccountService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;

import static com.project.fintech.web.ControllerTestSupport.USER;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Web-layer slice: only the controller + JSON + validation + exception handler are loaded (fast, no DB).
 * The app's JWT security config is not part of the slice, so Spring Boot's default one is used and the
 * tests log in with user(...) + csrf(). Real JWT security is covered by the integration tests.
 */
@WebMvcTest(AccountController.class)
class AccountControllerTest {

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    AccountService accountService;

    @Test
    void create_valid_returns201WithLocation() throws Exception {
        when(accountService.createAccount(eq(5L), any())).thenReturn(new AccountResponse(1L, "FT1000000000", 5L,
                AccountType.SAVINGS, CurrencyCode.INR, new BigDecimal("0.00"), AccountStatus.ACTIVE, Instant.now()));

        mockMvc.perform(post("/api/v1/accounts").with(user(USER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"SAVINGS\",\"currency\":\"INR\"}"))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/accounts/1"))
                .andExpect(jsonPath("$.success").value(true))
                .andExpect(jsonPath("$.data.accountNumber").value("FT1000000000"));
    }

    @Test
    void create_missingFields_returns400WithFieldErrors() throws Exception {
        mockMvc.perform(post("/api/v1/accounts").with(user(USER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.data.type").value("type is required"))
                .andExpect(jsonPath("$.data.currency").value("currency is required"));
    }

    @Test
    void create_unknownEnum_returns400() throws Exception {
        mockMvc.perform(post("/api/v1/accounts").with(user(USER)).with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"type\":\"GOLD\",\"currency\":\"INR\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Malformed request body"));
    }

    @Test
    void get_notFound_returns404() throws Exception {
        when(accountService.getAccount(5L, 999L)).thenThrow(new ResourceNotFoundException("Account not found with id 999"));
        mockMvc.perform(get("/api/v1/accounts/999").with(user(USER)).with(csrf()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("Account not found with id 999"));
    }

    @Test
    void get_nonNumericId_returns400() throws Exception {
        mockMvc.perform(get("/api/v1/accounts/abc").with(user(USER)).with(csrf()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Invalid value for parameter: id"));
    }
}
