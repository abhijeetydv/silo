package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.AdminUserCredentialResponse;
import com.abhijeetydv.silobackend.dto.AuthResponse;
import com.abhijeetydv.silobackend.dto.ChangePasswordRequest;
import com.abhijeetydv.silobackend.dto.CreateUserRequest;
import com.abhijeetydv.silobackend.dto.LoginRequest;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Verifies Flyway V5, Hibernate validation, and pessimistic-lock concurrency serialization
 * for concurrent password change and admin reset operations against PostgreSQL.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.m4.it", matches = "true")
class TemporaryPasswordPostgreSqlIntegrationTest {

    @Autowired
    private AdminUserService adminUserService;

    @Autowired
    private AuthService authService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @Autowired
    private JwtService jwtService;

    @Test
    void verifiesFlywayV5AndSerializesConcurrentPasswordChangeAndAdminReset() throws Exception {
        Integer maxVersion = jdbcTemplate.queryForObject(
                "SELECT max(version::int) FROM flyway_schema_history WHERE success = true", Integer.class);
        assertTrue(maxVersion != null && maxVersion >= 5);

        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        AdminUserCredentialResponse admin = adminUserService.createUser(
                new CreateUserRequest("Admin", "admin@silo.dev", "ADMIN"));
        AdminUserCredentialResponse target = adminUserService.createUser(
                new CreateUserRequest("Target", "target@silo.dev", "BACKEND"));

        String initialTemp = target.temporaryPassword();
        AuthResponse loginResp = authService.login(new LoginRequest("target@silo.dev", initialTemp));
        assertTrue(loginResp.mustChangePassword());
        String initialRestrictedJwt = loginResp.token();

        // Race: user changes password with initialTemp vs admin resets password concurrently.
        // Pessimistic write lock (SELECT ... FOR UPDATE) serializes them:
        // whichever runs second sees either changed password (change fails 401) or reset password (reset wins),
        // or change wins first and reset overwrites cleanly with incremented tokenVersion.
        // In all cases, tokenVersion increments monotonically and the losing/stale token is invalid.
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch go = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);

        Callable<Object> changeTask = () -> {
            ready.countDown();
            go.await();
            try {
                return authService.changePassword(
                        "target@silo.dev",
                        new ChangePasswordRequest(initialTemp, "ChangedPass#2026"));
            } catch (Exception ex) {
                return ex;
            }
        };

        Callable<Object> resetTask = () -> {
            ready.countDown();
            go.await();
            return adminUserService.resetPassword(target.user().id(), admin.user().email());
        };

        List<Future<Object>> futures = List.of(pool.submit(changeTask), pool.submit(resetTask));
        ready.await();
        go.countDown();

        Object changeResult = futures.get(0).get();
        Object resetResult = futures.get(1).get();
        pool.shutdown();

        assertTrue(resetResult instanceof AdminUserCredentialResponse);
        AdminUserCredentialResponse resetCreds = (AdminUserCredentialResponse) resetResult;

        User finalUser = userRepository.findById(target.user().id()).orElseThrow();
        var initialParsed = jwtService.parseToken(initialRestrictedJwt).orElseThrow();
        assertTrue(finalUser.getTokenVersion() > initialParsed.tokenVersion());

        if (changeResult instanceof AuthResponse changedAuth) {
            // Change ran first, then reset ran second:
            // Reset's temp password must be active, and changedAuth's tokenVersion is now stale!
            assertEquals(2, finalUser.getTokenVersion());
            assertTrue(finalUser.isMustChangePassword());
            assertNotNull(finalUser.getTempPasswordExpiresAt());
            assertTrue(passwordEncoder.matches(resetCreds.temporaryPassword(), finalUser.getPassword()));
            var changedParsed = jwtService.parseToken(changedAuth.token()).orElseThrow();
            assertTrue(changedParsed.tokenVersion() < finalUser.getTokenVersion());
        } else {
            // Reset ran first, so change failed because initialTemp no longer matched:
            assertEquals(1, finalUser.getTokenVersion());
            assertTrue(finalUser.isMustChangePassword());
            assertNotNull(finalUser.getTempPasswordExpiresAt());
            assertTrue(passwordEncoder.matches(resetCreds.temporaryPassword(), finalUser.getPassword()));
        }

        // Now complete changePassword with the winning reset temporary password
        AuthResponse finalAuth = authService.changePassword(
                "target@silo.dev",
                new ChangePasswordRequest(resetCreds.temporaryPassword(), "FinalPass#2026"));
        assertFalse(finalAuth.mustChangePassword());
        User afterFinalChange = userRepository.findById(target.user().id()).orElseThrow();
        assertFalse(afterFinalChange.isMustChangePassword());
        assertNull(afterFinalChange.getTempPasswordExpiresAt());
        assertEquals(finalUser.getTokenVersion() + 1, afterFinalChange.getTokenVersion());
    }
}
