package com.project.fintech.service;

import com.project.fintech.audit.AuditService;
import com.project.fintech.dto.common.PageResponse;
import com.project.fintech.dto.user.ChangePasswordRequest;
import com.project.fintech.dto.user.UpdateProfileRequest;
import com.project.fintech.dto.user.UserResponse;
import com.project.fintech.entity.AuditAction;
import com.project.fintech.entity.User;
import com.project.fintech.exception.BusinessRuleException;
import com.project.fintech.exception.ResourceNotFoundException;
import com.project.fintech.exception.UnauthorizedException;
import com.project.fintech.mapper.DtoMapper;
import com.project.fintech.redis.RedisTokenStore;
import com.project.fintech.repository.Specs;
import com.project.fintech.repository.UserRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class UserService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final RedisTokenStore tokenStore;
    private final AuditService auditService;

    public UserService(UserRepository userRepository, PasswordEncoder passwordEncoder, RedisTokenStore tokenStore,
                       AuditService auditService) {
        this.userRepository = userRepository;
        this.passwordEncoder = passwordEncoder;
        this.tokenStore = tokenStore;
        this.auditService = auditService;
    }

    @Transactional(readOnly = true)
    public UserResponse getUser(Long userId) {
        return DtoMapper.toResponse(find(userId));
    }

    @Transactional
    public UserResponse updateProfile(Long userId, UpdateProfileRequest request) {
        User user = find(userId);
        user.setFullName(request.fullName().trim());
        user.setPhone(request.phone());
        return DtoMapper.toResponse(user); // dirty checking: JPA writes the UPDATE at commit
    }

    @Transactional
    public void changePassword(Long userId, ChangePasswordRequest request) {
        User user = find(userId);
        if (!passwordEncoder.matches(request.currentPassword(), user.getPasswordHash())) {
            throw new UnauthorizedException("Current password is incorrect");
        }
        if (passwordEncoder.matches(request.newPassword(), user.getPasswordHash())) {
            throw new BusinessRuleException("New password must be different from the current password");
        }
        user.setPasswordHash(passwordEncoder.encode(request.newPassword()));
        tokenStore.revokeAllRefreshTokens(userId); // sign out other devices
        auditService.record(AuditAction.PASSWORD_CHANGED, "USER", userId, null);
    }

    // ---------------- admin ----------------

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> search(Boolean enabled, String emailContains, Pageable pageable) {
        Specification<User> spec = Specification.allOf(Specs.equal("enabled", enabled), Specs.emailContains(emailContains));
        return PageResponse.of(userRepository.findAll(spec, pageable), DtoMapper::toResponse);
    }

    @Transactional
    public UserResponse setEnabled(Long adminId, Long userId, boolean enabled, String reason) {
        if (adminId.equals(userId) && !enabled) {
            throw new BusinessRuleException("Administrators cannot deactivate themselves");
        }
        User user = find(userId);
        if (user.isEnabled() != enabled) {
            user.setEnabled(enabled);
            if (!enabled) {
                tokenStore.revokeAllRefreshTokens(userId);
            }
            auditService.record(enabled ? AuditAction.USER_ACTIVATED : AuditAction.USER_DEACTIVATED,
                    "USER", userId, reason);
        }
        return DtoMapper.toResponse(user);
    }

    private User find(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResourceNotFoundException("User not found with id " + userId));
    }
}
