package com.project.fintech.controller;

import com.project.fintech.dto.account.AccountResponse;
import com.project.fintech.dto.account.UpdateAccountStatusRequest;
import com.project.fintech.dto.admin.AuditLogResponse;
import com.project.fintech.dto.admin.FraudAlertResponse;
import com.project.fintech.dto.admin.ReviewFraudAlertRequest;
import com.project.fintech.dto.admin.UpdateUserStatusRequest;
import com.project.fintech.dto.common.ApiResponse;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.dto.transaction.TransactionFilter;
import com.project.fintech.dto.transaction.TransactionResponse;
import com.project.fintech.dto.user.UserResponse;
import com.project.fintech.entity.AccountStatus;
import com.project.fintech.entity.AlertSeverity;
import com.project.fintech.entity.AlertStatus;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.security.UserPrincipal;
import com.project.fintech.service.AccountService;
import com.project.fintech.service.AuditQueryService;
import com.project.fintech.service.FraudAlertService;
import com.project.fintech.service.TransactionQueryService;
import com.project.fintech.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springdoc.core.annotations.ParameterObject;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

/**
 * Admin-only endpoints. Protected twice (defence in depth): by URL in SecurityConfig and by
 * @PreAuthorize here, so moving this controller to another path cannot accidentally expose it.
 */
@RestController
@RequestMapping("/api/v1/admin")
@PreAuthorize("hasRole('ADMIN')")
@Tag(name = "6. Admin", description = "Requires role ADMIN")
public class AdminController {

    private final UserService userService;
    private final AccountService accountService;
    private final TransactionQueryService transactionQueryService;
    private final FraudAlertService fraudAlertService;
    private final AuditQueryService auditQueryService;

    public AdminController(UserService userService, AccountService accountService,
                           TransactionQueryService transactionQueryService, FraudAlertService fraudAlertService,
                           AuditQueryService auditQueryService) {
        this.userService = userService;
        this.accountService = accountService;
        this.transactionQueryService = transactionQueryService;
        this.fraudAlertService = fraudAlertService;
        this.auditQueryService = auditQueryService;
    }

    // ---- users ----

    @GetMapping("/users")
    @Operation(summary = "Search users (filter: enabled, email)")
    public ResponseEntity<ApiResponse<PageResponse<UserResponse>>> users(
            @RequestParam(required = false) Boolean enabled,
            @RequestParam(required = false) String email,
            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Users fetched", userService.search(enabled, email, pageable)));
    }

    @PatchMapping("/users/{id}/status")
    @Operation(summary = "Activate or deactivate a user (deactivation revokes their sessions)")
    public ResponseEntity<ApiResponse<UserResponse>> userStatus(@AuthenticationPrincipal UserPrincipal admin,
                                                                @PathVariable Long id,
                                                                @Valid @RequestBody UpdateUserStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("User status updated",
                userService.setEnabled(admin.getId(), id, request.enabled(), request.reason())));
    }

    // ---- accounts ----

    @GetMapping("/accounts")
    @Operation(summary = "Search accounts (filter: status, ownerId)")
    public ResponseEntity<ApiResponse<PageResponse<AccountResponse>>> accounts(
            @RequestParam(required = false) AccountStatus status,
            @RequestParam(required = false) Long ownerId,
            @ParameterObject @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Accounts fetched", accountService.search(status, ownerId, pageable)));
    }

    @PatchMapping("/accounts/{id}/status")
    @Operation(summary = "Freeze, unfreeze or close an account")
    public ResponseEntity<ApiResponse<AccountResponse>> accountStatus(@PathVariable Long id,
                                                                      @Valid @RequestBody UpdateAccountStatusRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Account status updated",
                accountService.changeStatus(id, request.status(), request.reason())));
    }

    // ---- transactions ----

    @GetMapping("/transactions")
    @Operation(summary = "Search all transactions (filter: status, type, accountId, from, to)")
    public ResponseEntity<ApiResponse<PageResponse<TransactionResponse>>> transactions(
            @ParameterObject TransactionFilter filter,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Transactions fetched", transactionQueryService.search(filter, pageable)));
    }

    // ---- fraud alerts ----

    @GetMapping("/fraud-alerts")
    @Operation(summary = "Alerts from the simulated risk engine (filter: status, severity, userId)")
    public ResponseEntity<ApiResponse<PageResponse<FraudAlertResponse>>> fraudAlerts(
            @RequestParam(required = false) AlertStatus status,
            @RequestParam(required = false) AlertSeverity severity,
            @RequestParam(required = false) Long userId,
            @ParameterObject @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Fraud alerts fetched",
                fraudAlertService.search(status, severity, userId, pageable)));
    }

    @PatchMapping("/fraud-alerts/{id}")
    @Operation(summary = "Mark an alert as REVIEWED or DISMISSED")
    public ResponseEntity<ApiResponse<FraudAlertResponse>> reviewAlert(@AuthenticationPrincipal UserPrincipal admin,
                                                                       @PathVariable Long id,
                                                                       @Valid @RequestBody ReviewFraudAlertRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Fraud alert updated",
                fraudAlertService.review(admin.getId(), id, request.status())));
    }

    // ---- audit ----

    @GetMapping("/audit-logs")
    @Operation(summary = "Audit trail (filter: action, actorUserId, from, to)")
    public ResponseEntity<ApiResponse<PageResponse<AuditLogResponse>>> auditLogs(
            @RequestParam(required = false) AuditAction action,
            @RequestParam(required = false) Long actorUserId,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE_TIME) Instant to,
            @ParameterObject @PageableDefault(size = 50, sort = "createdAt", direction = Sort.Direction.DESC)
            Pageable pageable) {
        return ResponseEntity.ok(ApiResponse.ok("Audit logs fetched",
                auditQueryService.search(action, actorUserId, from, to, pageable)));
    }
}
