package com.project.fintech.service;

import com.project.fintech.audit.AuditService;
import com.project.fintech.config.JwtProperties;
import com.project.fintech.dto.auth.AuthResponse;
import com.project.fintech.dto.auth.LoginRequest;
import com.project.fintech.dto.auth.RegisterRequest;
import com.project.fintech.dto.user.UserResponse;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.RoleName;
import com.project.fintech.entity.User;
import com.project.fintech.exception.ConflictException;
import com.project.fintech.exception.ForbiddenException;
import com.project.fintech.exception.UnauthorizedException;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.redis.RedisTokenStore;
import com.project.fintech.repository.RoleRepository;
import com.project.fintech.repository.UserRepository;
import com.project.fintech.security.CustomUserDetailsService;
import com.project.fintech.security.JwtService;
import com.project.fintech.security.UserPrincipal;
import org.springframework.security.authentication.AuthenticationManager;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.DisabledException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.Locale;

@Service
public class AuthService {

    private static final SecureRandom RANDOM = new SecureRandom();

    private final UserRepository userRepository;
    private final RoleRepository roleRepository;
    private final PasswordEncoder passwordEncoder;
    private final AuthenticationManager authenticationManager;
    private final JwtService jwtService;
    private final JwtProperties jwtProperties;
    private final RedisTokenStore tokenStore;
    private final CustomUserDetailsService userDetailsService;
    private final AuditService auditService;

    public AuthService(UserRepository userRepository, RoleRepository roleRepository, PasswordEncoder passwordEncoder,
                       AuthenticationManager authenticationManager, JwtService jwtService, JwtProperties jwtProperties,
                       RedisTokenStore tokenStore, CustomUserDetailsService userDetailsService,
                       AuditService auditService) {
        this.userRepository = userRepository;
        this.roleRepository = roleRepository;
        this.passwordEncoder = passwordEncoder;
        this.authenticationManager = authenticationManager;
        this.jwtService = jwtService;
        this.jwtProperties = jwtProperties;
        this.tokenStore = tokenStore;
        this.userDetailsService = userDetailsService;
        this.auditService = auditService;
    }

    @Transactional
    public UserResponse register(RegisterRequest request) {
        String email = normalizeEmail(request.email());
        if (userRepository.existsByEmail(email)) {
            throw new ConflictException("An account with this email already exists");
        }
        User user = new User(email, passwordEncoder.encode(request.password()), request.fullName().trim(),
                request.phone());
        user.addRole(roleRepository.findByName(RoleName.ROLE_USER)
                .orElseThrow(() -> new IllegalStateException("ROLE_USER missing - did Flyway run?")));
        User saved = userRepository.save(user);
        auditService.recordFor(saved.getId(), saved.getEmail(), AuditAction.USER_REGISTERED, "USER", saved.getId(), null);
        return DtoMapper.toResponse(saved);
    }

    public AuthResponse login(LoginRequest request) {
        String email = normalizeEmail(request.email());
        Authentication authentication;
        try {
            authentication = authenticationManager.authenticate(
                    UsernamePasswordAuthenticationToken.unauthenticated(email, request.password()));
        } catch (DisabledException e) {
            auditService.recordFor(null, email, AuditAction.LOGIN_FAILED, "USER", null, "Account deactivated");
            throw new ForbiddenException("This account has been deactivated");
        } catch (BadCredentialsException e) {
            // Same message for "no such user" and "wrong password", so emails cannot be probed.
            auditService.recordFor(null, email, AuditAction.LOGIN_FAILED, "USER", null, "Bad credentials");
            throw new UnauthorizedException("Invalid email or password");
        }
        UserPrincipal principal = (UserPrincipal) authentication.getPrincipal();
        auditService.recordFor(principal.getId(), principal.getEmail(), AuditAction.LOGIN_SUCCESS, "USER",
                principal.getId(), null);
        return issueTokens(principal);
    }

    /** Refresh-token rotation: the old token is consumed (single use) and a new pair is issued. */
    public AuthResponse refresh(String refreshToken) {
        Long userId = tokenStore.consumeRefreshToken(refreshToken)
                .orElseThrow(() -> new UnauthorizedException("Invalid or expired refresh token"));
        UserPrincipal principal = userDetailsService.loadUserById(userId)
                .filter(UserPrincipal::isEnabled)
                .orElseThrow(() -> new UnauthorizedException("User account is not active"));
        return issueTokens(principal);
    }

    /** Revokes the current access token (until it would have expired) and, optionally, the refresh token. */
    public void logout(UserPrincipal user, String jti, Instant accessTokenExpiresAt, String refreshToken) {
        if (jti != null && accessTokenExpiresAt != null) {
            tokenStore.denylistAccessToken(jti, Duration.between(Instant.now(), accessTokenExpiresAt));
        }
        if (refreshToken != null && !refreshToken.isBlank()) {
            tokenStore.consumeRefreshToken(refreshToken);
        }
        auditService.recordFor(user.getId(), user.getEmail(), AuditAction.LOGOUT, "USER", user.getId(), null);
    }

    private AuthResponse issueTokens(UserPrincipal principal) {
        JwtService.AccessToken accessToken = jwtService.generateAccessToken(principal);
        String refreshToken = newRefreshToken();
        tokenStore.storeRefreshToken(principal.getId(), refreshToken, jwtProperties.refreshTokenTtl());
        UserResponse user = userRepository.findById(principal.getId()).map(DtoMapper::toResponse)
                .orElseThrow(() -> new UnauthorizedException("User not found"));
        return new AuthResponse(accessToken.token(), refreshToken, "Bearer",
                jwtService.getAccessTokenTtl().toSeconds(), user);
    }

    /** 256 random bits. Opaque on purpose: unlike a JWT it carries no data and is only valid while Redis has it. */
    private static String newRefreshToken() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }

    static String normalizeEmail(String email) {
        return email.trim().toLowerCase(Locale.ROOT);
    }
}
