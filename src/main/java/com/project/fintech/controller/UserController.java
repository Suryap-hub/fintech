package com.project.fintech.controller;

import com.project.fintech.dto.common.ApiResponse;
import com.project.fintech.dto.user.ChangePasswordRequest;
import com.project.fintech.dto.user.UpdateProfileRequest;
import com.project.fintech.dto.user.UserResponse;
import com.project.fintech.security.UserPrincipal;
import com.project.fintech.service.UserService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@Tag(name = "2. Users", description = "The logged-in user's profile")
public class UserController {

    private final UserService userService;

    public UserController(UserService userService) {
        this.userService = userService;
    }

    @GetMapping("/me")
    @Operation(summary = "Get my profile")
    public ResponseEntity<ApiResponse<UserResponse>> me(@AuthenticationPrincipal UserPrincipal user) {
        return ResponseEntity.ok(ApiResponse.ok("Profile fetched", userService.getUser(user.getId())));
    }

    @PutMapping("/me")
    @Operation(summary = "Update my name and phone")
    public ResponseEntity<ApiResponse<UserResponse>> update(@AuthenticationPrincipal UserPrincipal user,
                                                            @Valid @RequestBody UpdateProfileRequest request) {
        return ResponseEntity.ok(ApiResponse.ok("Profile updated", userService.updateProfile(user.getId(), request)));
    }

    @PutMapping("/me/password")
    @Operation(summary = "Change my password (signs out my other sessions)")
    public ResponseEntity<ApiResponse<Void>> changePassword(@AuthenticationPrincipal UserPrincipal user,
                                                            @Valid @RequestBody ChangePasswordRequest request) {
        userService.changePassword(user.getId(), request);
        return ResponseEntity.ok(ApiResponse.ok("Password changed", null));
    }
}
