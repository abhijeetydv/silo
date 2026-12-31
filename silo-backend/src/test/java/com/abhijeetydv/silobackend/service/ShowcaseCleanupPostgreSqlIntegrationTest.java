package com.abhijeetydv.silobackend.service;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Isolated PostgreSQL integration test verifying {@link ShowcaseCleanupService}
 * removes all mutable records across all seven targets while preserving immutable
 * showcase records, vectors, and conversation messages.
 */
@SpringBootTest(properties = {
        "silo.showcase.cleanup.enabled=true"
})
@ActiveProfiles("test")
@EnabledIfSystemProperty(named = "silo.m8.it", matches = "true")
class ShowcaseCleanupPostgreSqlIntegrationTest {

    @Autowired
    private ShowcaseCleanupService showcaseCleanupService;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    @AfterEach
    void cleanTestArtifacts() {
        jdbcTemplate.update("DELETE FROM conversation_messages WHERE conversation_id IN "
                + "(SELECT id FROM conversations WHERE title LIKE 'cleanup-it-%')");
        jdbcTemplate.update("DELETE FROM conversations WHERE title LIKE 'cleanup-it-%'");
        jdbcTemplate.update("DELETE FROM vector_store WHERE metadata->>'documentId' IN "
                + "(SELECT id::text FROM documents WHERE file_name LIKE 'cleanup-it-%')");
        jdbcTemplate.update("DELETE FROM documents WHERE file_name LIKE 'cleanup-it-%'");
        jdbcTemplate.update("DELETE FROM users WHERE email LIKE 'cleanup-it-%'");
        jdbcTemplate.update("DELETE FROM role_hierarchy WHERE parent_role_id IN "
                + "(SELECT id FROM roles WHERE name LIKE 'CLEANUP_IT_%') "
                + "OR child_role_id IN (SELECT id FROM roles WHERE name LIKE 'CLEANUP_IT_%')");
        jdbcTemplate.update("DELETE FROM roles WHERE name LIKE 'CLEANUP_IT_%'");
    }

    @Test
    void cleanupRemovesAllMutableRecordsAcrossSevenTargets_whilePreservingImmutableData_andIsIdempotent() {
        // 1. Seed immutable roles + edge + user + document/vector + conversation/message
        Long immParentId = jdbcTemplate.queryForObject(
                "INSERT INTO roles (name, display_name, active, is_admin, is_immutable) "
                        + "VALUES ('CLEANUP_IT_IMM_PARENT', 'Imm Parent', true, false, true) RETURNING id",
                Long.class);
        Long immChildId = jdbcTemplate.queryForObject(
                "INSERT INTO roles (name, display_name, active, is_admin, is_immutable) "
                        + "VALUES ('CLEANUP_IT_IMM_CHILD', 'Imm Child', true, false, true) RETURNING id",
                Long.class);
        jdbcTemplate.update(
                "INSERT INTO role_hierarchy (parent_role_id, child_role_id, is_immutable) VALUES (?, ?, true)",
                immParentId, immChildId);

        Long immUserId = jdbcTemplate.queryForObject(
                "INSERT INTO users (email, name, password, role_id, active, is_immutable) "
                        + "VALUES ('cleanup-it-imm@example.com', 'Imm User', 'hash', ?, true, true) RETURNING id",
                Long.class, immChildId);

        UUID immDocId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO documents (id, file_name, content_hash, chunk_count, default_role_id, uploaded_by, created_at, is_immutable) "
                        + "VALUES (?, 'cleanup-it-imm.md', ?, 1, ?, ?, now(), true)",
                immDocId, UUID.randomUUID().toString().replace("-", ""), immChildId, immUserId);
        UUID immVecId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vector_store (id, content, metadata, embedding) VALUES (?, 'imm chunk', ?::json, array_fill(0.1, ARRAY[768])::vector)",
                immVecId, "{\"documentId\":\"" + immDocId + "\"}");

        UUID immConvId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO conversations (id, user_id, title, is_immutable, created_at, updated_at) "
                        + "VALUES (?, ?, 'cleanup-it-imm-conv', true, now(), now())",
                immConvId, immUserId);
        UUID immMsgId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO conversation_messages (id, conversation_id, role, content, sequence_number, insufficient_context, created_at) "
                        + "VALUES (?, ?, 'USER', 'imm msg', 1, false, now())",
                immMsgId, immConvId);

        // 2. Seed mutable records (including cross-references to immutable role/user)
        Long mutRole1Id = jdbcTemplate.queryForObject(
                "INSERT INTO roles (name, display_name, active, is_admin, is_immutable) "
                        + "VALUES ('CLEANUP_IT_MUT_1', 'Mut 1', true, false, false) RETURNING id",
                Long.class);
        Long mutRole2Id = jdbcTemplate.queryForObject(
                "INSERT INTO roles (name, display_name, active, is_admin, is_immutable) "
                        + "VALUES ('CLEANUP_IT_MUT_2', 'Mut 2', true, false, false) RETURNING id",
                Long.class);
        jdbcTemplate.update(
                "INSERT INTO role_hierarchy (parent_role_id, child_role_id, is_immutable) VALUES (?, ?, false)",
                mutRole1Id, mutRole2Id);

        // Mutable user referencing immutable role + mutable user referencing mutable role
        Long mutUserOnImmRoleId = jdbcTemplate.queryForObject(
                "INSERT INTO users (email, name, password, role_id, active, is_immutable) "
                        + "VALUES ('cleanup-it-mut1@example.com', 'Mut 1', 'hash', ?, true, false) RETURNING id",
                Long.class, immChildId);
        jdbcTemplate.update(
                "INSERT INTO users (email, name, password, role_id, active, is_immutable) "
                        + "VALUES ('cleanup-it-mut2@example.com', 'Mut 2', 'hash', ?, true, false)",
                mutRole1Id);

        // Mutable doc referencing immutable role + vector
        UUID mutDocId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO documents (id, file_name, content_hash, chunk_count, default_role_id, uploaded_by, created_at, is_immutable) "
                        + "VALUES (?, 'cleanup-it-mut.md', ?, 1, ?, ?, now(), false)",
                mutDocId, UUID.randomUUID().toString().replace("-", ""), immChildId, mutUserOnImmRoleId);
        UUID mutVecId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO vector_store (id, content, metadata, embedding) VALUES (?, 'mut chunk', ?::json, array_fill(0.2, ARRAY[768])::vector)",
                mutVecId, "{\"documentId\":\"" + mutDocId + "\"}");

        // Mutable conversation owned by immutable user + message
        UUID mutConvId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO conversations (id, user_id, title, is_immutable, created_at, updated_at) "
                        + "VALUES (?, ?, 'cleanup-it-mut-conv', false, now(), now())",
                mutConvId, immUserId);
        UUID mutMsgId = UUID.randomUUID();
        jdbcTemplate.update(
                "INSERT INTO conversation_messages (id, conversation_id, role, content, sequence_number, insufficient_context, created_at) "
                        + "VALUES (?, ?, 'USER', 'mut msg', 1, false, now())",
                mutMsgId, mutConvId);

        // 3. Execute cleanup twice (verifying idempotency)
        showcaseCleanupService.cleanupMutableData();
        showcaseCleanupService.cleanupMutableData();

        // 4. Verify all mutable targets are deleted
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM conversation_messages WHERE id = ?", Integer.class, mutMsgId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM conversations WHERE id = ?", Integer.class, mutConvId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM vector_store WHERE id = ?", Integer.class, mutVecId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM documents WHERE id = ?", Integer.class, mutDocId)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users WHERE is_immutable = false", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM role_hierarchy WHERE is_immutable = false", Integer.class)).isZero();
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM roles WHERE is_immutable = false", Integer.class)).isZero();

        // 5. Verify all immutable records remain intact
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM roles WHERE id IN (?, ?)", Integer.class, immParentId, immChildId)).isEqualTo(2);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM role_hierarchy WHERE parent_role_id = ? AND child_role_id = ?", Integer.class, immParentId, immChildId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM users WHERE id = ?", Integer.class, immUserId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM documents WHERE id = ?", Integer.class, immDocId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM vector_store WHERE id = ?", Integer.class, immVecId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM conversations WHERE id = ?", Integer.class, immConvId)).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject("SELECT count(*) FROM conversation_messages WHERE id = ?", Integer.class, immMsgId)).isEqualTo(1);
    }
}
