package com.project.fintech.dto.auth;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record RegisterRequest(
        @Schema(example = "surya@example.com")
        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid email address")
        @Size(max = 254)
        String email,

        @Schema(example = "Str0ng@Pass")
        @NotBlank(message = "password is required")
        @Size(min = 8, max = 72, message = "password must be 8-72 characters") // BCrypt uses only 72 bytes
        @Pattern(regexp = "^(?=.*[a-z])(?=.*[A-Z])(?=.*\\d)(?=.*[^A-Za-z0-9]).+$",
                message = "password needs an upper-case letter, a lower-case letter, a digit and a symbol")
        String password,

        @Schema(example = "Suryansh Pandey")
        @NotBlank(message = "fullName is required")
        @Size(max = 100)
        String fullName,

        @Schema(example = "+919999999999")
        @Pattern(regexp = "^\\+?[0-9]{10,15}$", message = "phone must be 10-15 digits, optionally starting with +")
        String phone
) {
    @Override
    public String toString() { // never log passwords
        return "RegisterRequest[email=" + email + ", fullName=" + fullName + "]";
    }
}
