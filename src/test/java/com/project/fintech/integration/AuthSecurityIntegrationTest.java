package com.project.fintech.integration;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AuthSecurityIntegrationTest extends IntegrationTestBase {

    @Test
    void protectedEndpoint_withoutToken_is401() throws Exception {
        mockMvc.perform(get("/api/v1/users/me"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.success").value(false));
    }

    @Test
    void garbageToken_is401WithReason() throws Exception {
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", "Bearer not-a-jwt"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid access token"));
    }

    @Test
    void registerLoginAndMe() throws Exception {
        TestUser user = newUser();
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", user.bearer()))
                .andExpect(status().isOk())
                .andExpect(header().exists("X-Correlation-Id"))
                .andExpect(jsonPath("$.data.email").value(user.email()))
                .andExpect(jsonPath("$.data.roles[0]").value("ROLE_USER"));
    }

    @Test
    void duplicateEmail_is409() throws Exception {
        TestUser user = newUser();
        mockMvc.perform(post("/api/v1/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + user.email().toUpperCase() + "\",\"password\":\"" + PASSWORD
                                + "\",\"fullName\":\"Copy\"}"))
                .andExpect(status().isConflict());
    }

    @Test
    void wrongPassword_is401_withGenericMessage() throws Exception {
        TestUser user = newUser();
        mockMvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + user.email() + "\",\"password\":\"Wrong@Pass1\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Invalid email or password"));
    }

    @Test
    void normalUser_cannotUseAdminEndpoints_but_adminCan() throws Exception {
        TestUser user = newUser();
        mockMvc.perform(get("/api/v1/admin/users").header("Authorization", user.bearer()))
                .andExpect(status().isForbidden());

        TestUser admin = login("admin@test.local", "Admin@Test123");
        mockMvc.perform(get("/api/v1/admin/users").header("Authorization", admin.bearer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.content").isArray());
    }

    @Test
    void refreshToken_rotates_andOldOneStopsWorking() throws Exception {
        TestUser user = newUser();
        String body = "{\"refreshToken\":\"" + user.refreshToken() + "\"}";
        mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.accessToken").isNotEmpty());
        mockMvc.perform(post("/api/v1/auth/refresh").contentType(MediaType.APPLICATION_JSON).content(body))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void logout_revokesAccessToken() throws Exception {
        TestUser user = newUser();
        mockMvc.perform(post("/api/v1/auth/logout").header("Authorization", user.bearer())
                        .contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isOk());
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", user.bearer()))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Token has been revoked"));
    }

    @Test
    void deactivatedUser_isLockedOutImmediately() throws Exception {
        TestUser user = newUser();
        TestUser admin = login("admin@test.local", "Admin@Test123");
        mockMvc.perform(org.springframework.test.web.servlet.request.MockMvcRequestBuilders
                        .patch("/api/v1/admin/users/" + user.id() + "/status")
                        .header("Authorization", admin.bearer()).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"enabled\":false,\"reason\":\"test\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.enabled").value(false));
        mockMvc.perform(get("/api/v1/users/me").header("Authorization", user.bearer()))
                .andExpect(status().isUnauthorized());
    }
}
