package com.project.fintech.dto.auth;

import jakarta.validation.constraints.Size;

/** The refresh token is optional: if given, it is revoked as well as the current access token. */
public record LogoutRequest(@Size(max = 200) String refreshToken) {
    @Override
    public String toString() {
        return "LogoutRequest[***]";
    }
}
