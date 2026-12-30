package com.project.fintech.controller;

import com.project.fintech.dto.common.ApiResponse;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.dto.transaction.DepositRequest;
import com.project.fintech.dto.transaction.TransactionFilter;
import com.project.fintech.dto.transaction.TransactionResponse;
import com.project.fintech.dto.transaction.TransferRequest;
import com.project.fintech.dto.transaction.WithdrawalRequest;
import com.project.fintech.entity.FailureReason;
import com.project.fintech.security.UserPrincipal;
import com.project.fintech.service.IdempotencyService;
import com.project.fintech.service.TransactionQueryService;
import com.project.fintech.service.TransactionService;
import com.project.fintech.service.TransactionSnapshot;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/transactions")
@Tag(name = "4. Transactions", description = "Deposits, withdrawals, transfers and history")
public class TransactionController {

    public static final String REPLAYED_HEADER = "Idempotent-Replayed";
    private static final String KEY_DOC = "Unique key per operation (e.g. a UUID). Retrying with the same key "
            + "returns the original result instead of moving money again.";

    private final TransactionService transactionService;
    private final TransactionQueryService queryService;

    public TransactionController(TransactionService transactionService, TransactionQueryService queryService) {
        this.transactionService = transactionService;
        this.queryService = queryService;
    }

    @PostMapping("/deposit")
    @Operation(summary = "Deposit money into one of my accounts (simulated cash deposit)")
    public ResponseEntity<ApiResponse<TransactionResponse>> deposit(
            @AuthenticationPrincipal UserPrincipal user,
            @Parameter(description = KEY_DOC, required = true) @RequestHeader(IdempotencyService.HEADER) String key,
            @Valid @RequestBody DepositRequest request) {
        return respond(transactionService.deposit(user.getId(), key, request));
    }

    @PostMapping("/withdraw")
    @Operation(summary = "Withdraw money from one of my accounts")
    public ResponseEntity<ApiResponse<TransactionResponse>> withdraw(
            @AuthenticationPrincipal UserPrincipal user,
            @Parameter(description = KEY_DOC, required = true) @RequestHeader(IdempotencyService.HEADER) String key,
            @Valid @RequestBody WithdrawalRequest request) {
        return respond(transactionService.withdraw(user.getId(), key, request));
    }

    @PostMapping("/transfer")
    @Operation(summary = "Transfer money from my account to any account number (same currency)")
    public ResponseEntity<ApiResponse<TransactionResponse>> transfer(
            @AuthenticationPrincipal UserPrincipal user,
            @Parameter(description = KEY_DOC, required = true) @RequestHeader(IdempotencyService.HEADER) String key,
            @Valid @RequestBody TransferRequest request) {
        return respond(transactionService.transfer(user.getId(), key, request));
    }

    @GetMapping
    @Operation(summary = "My transaction history (filter by status, type, accountId, from, to; paginated; sortable)")
    public ResponseEntity<ApiResponse<PageResponse<TransactionResponse>>> history(
            @AuthenticationPrincipal UserPrincipal user,
            @ParameterObject TransactionFilter filter,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Transactions fetched", queryService.history(user.getId(), filter, pageable)));
    }

    @GetMapping("/{transactionId}")
    @Operation(summary = "Get one transaction and its current status")
    public ResponseEntity<ApiResponse<TransactionResponse>> get(@AuthenticationPrincipal UserPrincipal user,
                                                                @PathVariable UUID transactionId) {
        return ResponseEntity.ok(ApiResponse.ok("Transaction fetched",
                queryService.get(user.getId(), user.isAdmin(), transactionId)));
    }

    /**
     * SUCCESS -> 201 Created. FAILED (e.g. insufficient funds) -> 422 with the failed transaction in the body,
     * because the transaction record exists and can be looked up later.
     */
    private static ResponseEntity<ApiResponse<TransactionResponse>> respond(IdempotencyService.IdempotentResult result) {
        TransactionSnapshot tx = result.transaction();
        ResponseEntity.BodyBuilder builder = tx.isFailed()
                ? ResponseEntity.status(HttpStatus.UNPROCESSABLE_ENTITY)
                : ResponseEntity.created(URI.create("/api/v1/transactions/" + tx.reference()));
        builder.header(REPLAYED_HEADER, String.valueOf(result.replayed()));
        ApiResponse<TransactionResponse> body = tx.isFailed()
                ? ApiResponse.error("Transaction failed: " + reasonMessage(tx.failureReason()), tx.toResponse())
                : ApiResponse.ok("Transaction successful", tx.toResponse());
        return builder.body(body);
    }

    private static String reasonMessage(String code) {
        try {
            return FailureReason.valueOf(code).message();
        } catch (RuntimeException e) {
            return code;
        }
    }
}
