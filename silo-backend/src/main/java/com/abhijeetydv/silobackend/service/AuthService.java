package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.AuthResponse;
import com.abhijeetydv.silobackend.dto.ChangePasswordRequest;
import com.abhijeetydv.silobackend.dto.LoginRequest;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.Locale;

/**
 * Handles credential verification, active-account checks, and password changes, returning signed JWTs.
 */
@Service
@RequiredArgsConstructor
public class AuthService {

    private final UserRepository userRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;

    public AuthResponse login(LoginRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmail(normalizedEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials"));

        if (!passwordEncoder.matches(request.password(), user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Invalid credentials");
        }

        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "User account is deactivated");
        }

        RoleEntity role = user.getRole();
        if (role == null || !role.isActive()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Assigned role is inactive");
        }

        if (user.isMustChangePassword()
                && (user.getTempPasswordExpiresAt() == null
                || !user.getTempPasswordExpiresAt().isAfter(Instant.now()))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Temporary password has expired. Please contact an administrator.");
        }

        String roleName = role.getName();
        String token = jwtService.generateToken(
                user.getEmail(),
                roleName,
                user.getTokenVersion(),
                user.isMustChangePassword());
        return new AuthResponse(token, user.getName(), user.getEmail(), roleName, user.isMustChangePassword());
    }

    @Transactional
    public AuthResponse changePassword(String email, ChangePasswordRequest request) {
        if (email == null) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Authentication required");
        }
        String normalizedEmail = email.trim().toLowerCase(Locale.ROOT);
        User user = userRepository.findByEmailForUpdate(normalizedEmail)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.UNAUTHORIZED, "User not found"));

        if (user.isImmutable()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Protected showcase user password cannot be changed");
        }

        if (!user.isActive()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "User account is deactivated");
        }

        RoleEntity role = user.getRole();
        if (role == null || !role.isActive()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Assigned role is inactive");
        }

        if (user.isMustChangePassword()
                && (user.getTempPasswordExpiresAt() == null
                || !user.getTempPasswordExpiresAt().isAfter(Instant.now()))) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Temporary password has expired. Please contact an administrator.");
        }

        if (!passwordEncoder.matches(request.currentPassword(), user.getPassword())) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Current password is incorrect");
        }

        PasswordPolicy.validate(request.newPassword());

        if (passwordEncoder.matches(request.newPassword(), user.getPassword())) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "New password must differ from current password");
        }

        user.setPassword(passwordEncoder.encode(request.newPassword()));
        user.setMustChangePassword(false);
        user.setTempPasswordExpiresAt(null);
        user.setTokenVersion(user.getTokenVersion() + 1);

        User saved = userRepository.saveAndFlush(user);
        String roleName = role.getName();
        String token = jwtService.generateToken(saved.getEmail(), roleName, saved.getTokenVersion(), false);
        return new AuthResponse(token, saved.getName(), saved.getEmail(), roleName, false);
    }
}
