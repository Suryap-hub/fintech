package com.project.fintech.web;

import com.project.fintech.security.UserPrincipal;
import org.springframework.security.core.authority.SimpleGrantedAuthority;

import java.util.List;

final class ControllerTestSupport {

    static final UserPrincipal USER = new UserPrincipal(5L, "surya@example.com", "hash", true,
            List.of(new SimpleGrantedAuthority("ROLE_USER")));

    private ControllerTestSupport() {
    }
}
