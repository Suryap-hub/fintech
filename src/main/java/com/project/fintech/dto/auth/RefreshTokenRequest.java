package com.project.fintech.dto.auth;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record RefreshTokenRequest(
        @NotBlank(message = "refreshToken is required") @Size(max = 200) String refreshToken
) {
    @Override
    public String toString() {
        return "RefreshTokenRequest[***]";
    }
}
