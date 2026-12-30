package com.project.fintech.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record LoginRequest(
        @Schema(example = "surya@example.com") @NotBlank(message = "email is required") @Size(max = 254) String email,
        @Schema(example = "Str0ng@Pass") @NotBlank(message = "password is required") @Size(max = 72) String password
) {
    @Override
    public String toString() {
        return "LoginRequest[email=" + email + "]";
    }
}
