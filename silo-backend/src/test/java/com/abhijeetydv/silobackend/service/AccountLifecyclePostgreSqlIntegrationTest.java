package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.AdminUserResponse;
import com.abhijeetydv.silobackend.dto.CreateUserRequest;
import com.abhijeetydv.silobackend.model.Conversation;
import com.abhijeetydv.silobackend.model.ConversationMessage;
import com.abhijeetydv.silobackend.model.DocumentRecord;
import com.abhijeetydv.silobackend.model.RoleEntity;
import com.abhijeetydv.silobackend.model.User;
import com.abhijeetydv.silobackend.repository.ConversationRepository;
import com.abhijeetydv.silobackend.repository.DocumentRepository;
import com.abhijeetydv.silobackend.repository.RoleRepository;
import com.abhijeetydv.silobackend.repository.UserRepository;
import com.abhijeetydv.silobackend.security.JwtService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.server.ResponseStatusException;

import java.time.Instant;
import java.util.List;
import java.util.UUID;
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
 * Verifies Flyway V4, account lifecycle persistence, FK ON DELETE SET NULL preservation,
 * and concurrent last-active-admin advisory lock protection against PostgreSQL.
 */
@SpringBootTest
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.m3.lifecycle.it", matches = "true")
class AccountLifecyclePostgreSqlIntegrationTest {

    @Autowired
    private AdminUserService adminUserService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private RoleRepository roleRepository;

    @Autowired
    private DocumentRepository documentRepository;

    @Autowired
    private ConversationRepository conversationRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private JwtService jwtService;

    @Test
    void preservesDocumentsVectorsAndConversationsOnPermanentDeletionAndSerializesConcurrentAdminProtection()
            throws Exception {
        // 1. Verify Flyway V4 applied and start with clean tables for deterministic admin count
        Integer maxVersion = jdbcTemplate.queryForObject(
                "SELECT max(version::int) FROM flyway_schema_history WHERE success = true", Integer.class);
        assertTrue(maxVersion != null && maxVersion >= 4);

        jdbcTemplate.execute("DELETE FROM vector_store");
        conversationRepository.deleteAll();
        documentRepository.deleteAll();
        userRepository.deleteAll();

        // 2. Create two ADMINs and one BACKEND user
        AdminUserResponse admin1 = adminUserService.createUser(
                new CreateUserRequest("Admin One", "admin1@silo.dev", "ADMIN")).user();
        AdminUserResponse admin2 = adminUserService.createUser(
                new CreateUserRequest("Admin Two", "admin2@silo.dev", "ADMIN")).user();
        AdminUserResponse dev = adminUserService.createUser(
                new CreateUserRequest("Dev User", "dev@silo.dev", "BACKEND")).user();

        assertTrue(admin1.isAdmin());
        assertTrue(admin1.active());
        assertNotNull(admin1.createdAt());

        // 3. Seed document, vector_store row, and conversation+message owned by dev
        User devEntity = userRepository.findById(dev.id()).orElseThrow();
        RoleEntity backendRole = roleRepository.findByNameIgnoreCase("BACKEND").orElseThrow();
        DocumentRecord doc = documentRepository.saveAndFlush(DocumentRecord.builder()
                .fileName("m3-preserve-test.md")
                .contentHash("hash-" + UUID.randomUUID())
                .defaultRole(backendRole)
                .uploadedBy(devEntity)
                .chunkCount(1)
                .build());

        UUID vectorId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vector_store (id, content, metadata) VALUES (?, ?, ?::json)",
                vectorId,
                "Preserved vector content",
                "{\"documentId\":\"" + doc.getId() + "\",\"role\":\"BACKEND\"}");

        Conversation conv = Conversation.builder()
                .user(devEntity)
                .title("Preserved Chat")
                .build();
        conv.getMessages().add(ConversationMessage.builder()
                .conversation(conv)
                .role(ConversationMessage.MessageRole.USER)
                .content("Hello?")
                .insufficientContext(false)
                .sequenceNumber(0)
                .build());
        Conversation savedConv = conversationRepository.saveAndFlush(conv);

        // 4. Permanently delete dev -> documents, vector_store, conversations, and messages must remain intact
        adminUserService.deleteUser(dev.id(), admin1.email());

        assertFalse(userRepository.existsById(dev.id()));
        DocumentRecord preservedDoc = documentRepository.findById(doc.getId()).orElseThrow();
        assertNull(preservedDoc.getUploadedBy());
        Integer vectorCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM vector_store WHERE id = ?", Integer.class, vectorId);
        assertEquals(1, vectorCount);
        Conversation preservedConv = conversationRepository.findById(savedConv.getId()).orElseThrow();
        assertNull(preservedConv.getUser());
        Integer msgCount = jdbcTemplate.queryForObject(
                "SELECT count(*) FROM conversation_messages WHERE conversation_id = ?", Integer.class, savedConv.getId());
        assertEquals(1, msgCount);

        // 5. Concurrent deactivation of the last 2 admins -> exactly 1 succeeds, 1 fails 409, >= 1 active admin remains
        CountDownLatch ready = new CountDownLatch(2);
        CountDownLatch start = new CountDownLatch(1);
        try (ExecutorService pool = Executors.newFixedThreadPool(2)) {
            Callable<Integer> deactivateAdmin1 = () -> {
                ready.countDown();
                start.await();
                try {
                    adminUserService.updateUserStatus(admin1.id(), false, admin2.email());
                    return 200;
                } catch (ResponseStatusException ex) {
                    return ex.getStatusCode().value();
                }
            };
            Callable<Integer> deactivateAdmin2 = () -> {
                ready.countDown();
                start.await();
                try {
                    adminUserService.updateUserStatus(admin2.id(), false, admin1.email());
                    return 200;
                } catch (ResponseStatusException ex) {
                    return ex.getStatusCode().value();
                }
            };

            Future<Integer> f1 = pool.submit(deactivateAdmin1);
            Future<Integer> f2 = pool.submit(deactivateAdmin2);
            ready.await();
            start.countDown();

            List<Integer> outcomes = List.of(f1.get(), f2.get());
            assertTrue(outcomes.contains(200), "Expected one deactivation to succeed: " + outcomes);
            assertTrue(outcomes.contains(HttpStatus.CONFLICT.value()),
                    "Expected one deactivation to fail with 409 CONFLICT: " + outcomes);
            assertEquals(1L, userRepository.countByRoleIsAdminTrueAndActiveTrue());
        }
    }
}
