package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.AdminUserCredentialResponse;
import com.abhijeetydv.silobackend.dto.AdminUserResponse;
import com.abhijeetydv.silobackend.dto.CreateUserRequest;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Locale;

/**
 * Admin-only user lifecycle and role management with atomic tokenVersion invalidation.
 */
@Service
public class AdminUserService {

    private static final long ADMIN_USER_ADVISORY_LOCK_KEY = 918273646L;
    private static final Duration TEMP_PASSWORD_TTL = Duration.ofHours(48);

    private final UserRepository userRepository;
    private final RoleHierarchyService roleHierarchyService;
    private final PasswordEncoder passwordEncoder;
    private final TemporaryPasswordGenerator temporaryPasswordGenerator;
    private final DocumentRepository documentRepository;
    private final ConversationRepository conversationRepository;
    private final JdbcTemplate jdbcTemplate;

    @Autowired
    public AdminUserService(
            UserRepository userRepository,
            RoleHierarchyService roleHierarchyService,
            PasswordEncoder passwordEncoder,
            TemporaryPasswordGenerator temporaryPasswordGenerator,
            DocumentRepository documentRepository,
            ConversationRepository conversationRepository,
            @Autowired(required = false) JdbcTemplate jdbcTemplate) {
        this.userRepository = userRepository;
        this.roleHierarchyService = roleHierarchyService;
        this.passwordEncoder = passwordEncoder;
        this.temporaryPasswordGenerator = temporaryPasswordGenerator;
        this.documentRepository = documentRepository;
        this.conversationRepository = conversationRepository;
        this.jdbcTemplate = jdbcTemplate;
    }

    @Transactional(readOnly = true)
    public List<AdminUserResponse> listAllUsers() {
        return userRepository.findAllByOrderByIdAsc()
                .stream()
                .map(AdminUserResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public AdminUserResponse getUser(Long userId) {
        return AdminUserResponse.from(loadUserOrThrow(userId));
    }

    @Transactional
    public AdminUserCredentialResponse createUser(CreateUserRequest request) {
        String normalizedEmail = request.email().trim().toLowerCase(Locale.ROOT);
        if (userRepository.existsByEmail(normalizedEmail)) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered");
        }

        RoleEntity role = roleHierarchyService.requireActiveRole(request.role());
        String tempPassword = temporaryPasswordGenerator.generate();

        User user = User.builder()
                .name(request.name().trim())
                .email(normalizedEmail)
                .password(passwordEncoder.encode(tempPassword))
                .role(role)
                .active(true)
                .mustChangePassword(true)
                .tempPasswordExpiresAt(Instant.now().plus(TEMP_PASSWORD_TTL))
                .tokenVersion(0)
                .build();

        try {
            User saved = userRepository.saveAndFlush(user);
            return new AdminUserCredentialResponse(AdminUserResponse.from(saved), tempPassword);
        } catch (DataIntegrityViolationException ex) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Email already registered", ex);
        }
    }

    @Transactional
    public AdminUserCredentialResponse resetPassword(Long userId, String callerEmail) {
        User target = loadUserForUpdateOrThrow(userId);
        ensureMutable(target);

        if (isSelf(target, callerEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admins cannot reset their own password");
        }

        String tempPassword = temporaryPasswordGenerator.generate();
        target.setPassword(passwordEncoder.encode(tempPassword));
        target.setMustChangePassword(true);
        target.setTempPasswordExpiresAt(Instant.now().plus(TEMP_PASSWORD_TTL));
        target.setTokenVersion(target.getTokenVersion() + 1);

        User saved = userRepository.saveAndFlush(target);
        return new AdminUserCredentialResponse(AdminUserResponse.from(saved), tempPassword);
    }

    @Transactional
    public AdminUserResponse updateUserRole(Long userId, String targetRoleName, String callerEmail) {
        RoleEntity targetRole = roleHierarchyService.requireActiveRole(targetRoleName);
        if (targetRole.isAdmin()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Administrator roles cannot be assigned via user role update");
        }

        User target = loadUserForUpdateOrThrow(userId);
        ensureMutable(target);

        if (isSelf(target, callerEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admins cannot modify their own role");
        }

        if (target.getRole().isAdmin()) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Administrator accounts cannot be modified");
        }

        target.setRole(targetRole);
        target.setTokenVersion(target.getTokenVersion() + 1);
        User saved = userRepository.saveAndFlush(target);
        return AdminUserResponse.from(saved);
    }

    @Transactional
    public AdminUserResponse updateUserStatus(Long userId, boolean active, String callerEmail) {
        if (!active) {
            acquireAdminUserAdvisoryLock();
        }

        User target = loadUserForUpdateOrThrow(userId);
        ensureMutable(target);

        if (!active && isSelf(target, callerEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admins cannot deactivate their own account");
        }

        if (target.isActive() == active) {
            return AdminUserResponse.from(target);
        }

        if (!active) {
            if (target.getRole().isAdmin() && userRepository.countByRoleIsAdminTrueAndActiveTrue() <= 1) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Cannot deactivate the last active administrator");
            }
            target.setActive(false);
            target.setTokenVersion(target.getTokenVersion() + 1);
        } else {
            target.setActive(true);
        }

        User saved = userRepository.saveAndFlush(target);
        return AdminUserResponse.from(saved);
    }

    @Transactional
    public void deleteUser(Long userId, String callerEmail) {
        acquireAdminUserAdvisoryLock();

        User target = loadUserForUpdateOrThrow(userId);
        ensureMutable(target);

        if (isSelf(target, callerEmail)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Admins cannot delete their own account");
        }

        if (target.getRole().isAdmin()
                && target.isActive()
                && userRepository.countByRoleIsAdminTrueAndActiveTrue() <= 1) {
            throw new ResponseStatusException(
                    HttpStatus.CONFLICT,
                    "Cannot delete the last active administrator");
        }

        documentRepository.clearUploadedBy(userId);
        conversationRepository.clearUser(userId);
        userRepository.delete(target);
        userRepository.flush();
    }

    private void acquireAdminUserAdvisoryLock() {
        if (jdbcTemplate != null) {
            jdbcTemplate.queryForObject(
                    "SELECT pg_advisory_xact_lock(?)",
                    Object.class,
                    ADMIN_USER_ADVISORY_LOCK_KEY);
        }
    }

    private User loadUserOrThrow(Long userId) {
        return userRepository.findById(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private User loadUserForUpdateOrThrow(Long userId) {
        return userRepository.findByIdForUpdate(userId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "User not found"));
    }

    private void ensureMutable(User target) {
        if (target.isImmutable()) {
            throw new ResponseStatusException(
                    HttpStatus.FORBIDDEN,
                    "Protected showcase user cannot be modified or deleted");
        }
    }

    private boolean isSelf(User target, String callerEmail) {
        return callerEmail != null && target.getEmail().equalsIgnoreCase(callerEmail);
    }
}
