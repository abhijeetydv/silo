package com.abhijeetydv.silobackend.controller;

import com.abhijeetydv.silobackend.dto.AdminUserCredentialResponse;
import com.abhijeetydv.silobackend.dto.AdminUserResponse;
import com.abhijeetydv.silobackend.dto.CreateUserRequest;
import com.abhijeetydv.silobackend.dto.UpdateUserRoleRequest;
import com.abhijeetydv.silobackend.dto.UpdateUserStatusRequest;
import com.abhijeetydv.silobackend.security.JwtService.JwtPrincipal;
import com.abhijeetydv.silobackend.service.AdminUserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Admin-only endpoints for user lifecycle, status, and role management.
 */
@RestController
@RequestMapping("/api/admin/users")
@RequiredArgsConstructor
public class AdminUserController {

    private final AdminUserService adminUserService;

    @GetMapping
    public ResponseEntity<List<AdminUserResponse>> listUsers() {
        return ResponseEntity.ok(adminUserService.listAllUsers());
    }

    @GetMapping("/{userId}")
    public ResponseEntity<AdminUserResponse> getUser(@PathVariable Long userId) {
        return ResponseEntity.ok(adminUserService.getUser(userId));
    }

    @PostMapping
    public ResponseEntity<AdminUserCredentialResponse> createUser(@Valid @RequestBody CreateUserRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminUserService.createUser(request));
    }

    @PostMapping("/{userId}/reset-password")
    public ResponseEntity<AdminUserCredentialResponse> resetPassword(
            @PathVariable Long userId,
            @AuthenticationPrincipal JwtPrincipal principal) {
        String callerEmail = principal != null ? principal.email() : null;
        return ResponseEntity.ok(adminUserService.resetPassword(userId, callerEmail));
    }

    @PatchMapping("/{userId}/role")
    public ResponseEntity<AdminUserResponse> updateUserRole(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateUserRoleRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        String callerEmail = principal != null ? principal.email() : null;
        return ResponseEntity.ok(adminUserService.updateUserRole(userId, request.role(), callerEmail));
    }

    @PatchMapping("/{userId}/status")
    public ResponseEntity<AdminUserResponse> updateUserStatus(
            @PathVariable Long userId,
            @Valid @RequestBody UpdateUserStatusRequest request,
            @AuthenticationPrincipal JwtPrincipal principal) {
        String callerEmail = principal != null ? principal.email() : null;
        return ResponseEntity.ok(adminUserService.updateUserStatus(userId, request.active(), callerEmail));
    }

    @DeleteMapping("/{userId}")
    public ResponseEntity<Void> deleteUser(
            @PathVariable Long userId,
            @AuthenticationPrincipal JwtPrincipal principal) {
        String callerEmail = principal != null ? principal.email() : null;
        adminUserService.deleteUser(userId, callerEmail);
        return ResponseEntity.noContent().build();
    }
}
