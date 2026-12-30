package com.project.fintech.controller;

import com.project.fintech.dto.auth.AuthResponse;
import com.project.fintech.dto.auth.LoginRequest;
import com.project.fintech.dto.auth.LogoutRequest;
import com.project.fintech.dto.auth.RefreshTokenRequest;
import com.project.fintech.dto.auth.RegisterRequest;
import com.project.fintech.dto.common.ApiResponse;
import com.project.fintech.dto.user.UserResponse;
import com.project.fintech.security.JwtAuthenticationFilter;
import com.project.fintech.security.UserPrincipal;
import com.project.fintech.service.AuthService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;

@RestController
@RequestMapping("/api/v1/auth")
@Tag(name = "1. Authentication", description = "Register, login, refresh and logout")
public class AuthController {

    private final AuthService authService;

    public AuthController(AuthService authService) {
        this.authService = authService;
    }

    @PostMapping("/register")
    @SecurityRequirements // public endpoint: no token needed
    @Operation(summary = "Register a new customer (role USER)")
    public ResponseEntity<ApiResponse<UserResponse>> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResponse.ok("Registration successful", authService.register(request)));
    }

    @PostMapping("/login")
    @SecurityRequirements
    @Operation(summary = "Log in and receive an access token (15 min) and a refresh token (7 days)")
    public ResponseEntity<ApiResponse<AuthResponse>> login(@Valid @RequestBody LoginRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Login successful", authService.login(request)));
    }

    @PostMapping("/refresh")
    @SecurityRequirements
    @Operation(summary = "Exchange a refresh token for a new token pair (the old refresh token stops working)")
    public ResponseEntity<ApiResponse<AuthResponse>> refresh(@Valid @RequestBody RefreshTokenRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Token refreshed", authService.refresh(request.refreshToken())));
    }

    @PostMapping("/logout")
    @Operation(summary = "Revoke the current access token and (optionally) the refresh token")
    public ResponseEntity<ApiResponse<Void>> logout(@AuthenticationPrincipal UserPrincipal user,
                                                    @Valid @RequestBody(required = false) LogoutRequest request,
                                                    HttpServletRequest httpRequest) {
        String jti = (String) httpRequest.getAttribute(JwtAuthenticationFilter.JTI_ATTRIBUTE);
        Instant expiresAt = (Instant) httpRequest.getAttribute(JwtAuthenticationFilter.EXPIRES_AT_ATTRIBUTE);
        authService.logout(user, jti, expiresAt, request == null ? null : request.refreshToken());
        return ResponseEntity.ok(ApiResponse.ok("Logged out", null));
    }
}
