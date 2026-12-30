package com.project.fintech.dto.auth;

import com.project.fintech.dto.user.UserResponse;

public record AuthResponse(
        String accessToken,
        String refreshToken,
        String tokenType,
        long expiresInSeconds,
        UserResponse user
) {
    @Override
    public String toString() {
        return "AuthResponse[user=" + user + "]";
    }
}
