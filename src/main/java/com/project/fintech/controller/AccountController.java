package com.project.fintech.controller;

import com.project.fintech.dto.account.AccountResponse;
import com.project.fintech.dto.account.BalanceResponse;
import com.project.fintech.dto.account.CreateAccountRequest;
import com.project.fintech.dto.common.ApiResponse;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.security.UserPrincipal;
import com.project.fintech.service.AccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/accounts")
@Tag(name = "3. Accounts", description = "The logged-in user's bank accounts")
public class AccountController {

    private final AccountService accountService;

    public AccountController(AccountService accountService) {   // constructor injection
        this.accountService = accountService;
    }

    @PostMapping
    @Operation(summary = "Open a savings or current account")
    public ResponseEntity<ApiResponse<AccountResponse>> create(@AuthenticationPrincipal UserPrincipal user,
                                                               @Valid @RequestBody CreateAccountRequest request) {
        AccountResponse created = accountService.createAccount(user.getId(), request);
        return ResponseEntity.created(URI.create("/api/v1/accounts/" + created.id()))
                .body(ApiResponse.ok("Account created", created));
    }

    @GetMapping
    @Operation(summary = "List my accounts (paginated, sortable)")
    public ResponseEntity<ApiResponse<PageResponse<AccountResponse>>> list(
            @AuthenticationPrincipal UserPrincipal user,
            @ParameterObject @PageableDefault(size = 20, sort = "id", direction = Sort.Direction.ASC) Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Accounts fetched", accountService.getMyAccounts(user.getId(), pageable)));
    }

    @GetMapping("/{id}")
    @Operation(summary = "Get one of my accounts")
    public ResponseEntity<ApiResponse<AccountResponse>> get(@AuthenticationPrincipal UserPrincipal user,
                                                            @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Account fetched", accountService.getAccount(user.getId(), id)));
    }

    @GetMapping("/{id}/balance")
    @Operation(summary = "Get the available balance (always read from the database, never cached)")
    public ResponseEntity<ApiResponse<BalanceResponse>> balance(@AuthenticationPrincipal UserPrincipal user,
                                                                @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Balance fetched", accountService.getBalance(user.getId(), id)));
    }

    @PostMapping("/{id}/close")
    @Operation(summary = "Close one of my accounts (balance must be zero)")
    public ResponseEntity<ApiResponse<AccountResponse>> close(@AuthenticationPrincipal UserPrincipal user,
                                                              @PathVariable Long id) {
        return ResponseEntity.ok(ApiResponse.ok("Account closed", accountService.closeAccount(user.getId(), id)));
    }
}
