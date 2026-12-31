package com.abhijeetydv.silobackend.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Deletes all mutable ({@code is_immutable = false}) showcase records during application startup
 * before the embedded web server begins accepting HTTP requests.
 *
 * <p>Disabled by default; enabled only when {@code silo.showcase.cleanup.enabled=true}
 * ({@code SHOWCASE_CLEANUP_ENABLED=true}).
 */
@Service
@ConditionalOnProperty(name = "silo.showcase.cleanup.enabled", havingValue = "true")
@RequiredArgsConstructor
@Slf4j
public class ShowcaseCleanupService implements InitializingBean {

    private static final long SHOWCASE_CLEANUP_ADVISORY_LOCK_KEY = 918273647L;

    private final JdbcTemplate jdbcTemplate;
    private final TransactionTemplate transactionTemplate;
    private final RoleHierarchyService roleHierarchyService;

    @Override
    public void afterPropertiesSet() {
        cleanupMutableData();
    }

    /**
     * Atomically removes all mutable records across conversations, vectors, documents,
     * users, role hierarchy edges, and roles while leaving {@code is_immutable = true}
     * showcase records untouched.
     */
    public void cleanupMutableData() {
        int[] counts = new int[7];
        transactionTemplate.executeWithoutResult(status -> {
            jdbcTemplate.queryForObject(
                    "SELECT pg_advisory_xact_lock(?)",
                    Object.class,
                    SHOWCASE_CLEANUP_ADVISORY_LOCK_KEY);

            counts[0] = jdbcTemplate.update(
                    "DELETE FROM conversation_messages WHERE conversation_id IN "
                            + "(SELECT id FROM conversations WHERE is_immutable = false)");
            counts[1] = jdbcTemplate.update(
                    "DELETE FROM conversations WHERE is_immutable = false");
            counts[2] = jdbcTemplate.update(
                    "DELETE FROM vector_store WHERE metadata->>'documentId' IN "
                            + "(SELECT id::text FROM documents WHERE is_immutable = false)");
            counts[3] = jdbcTemplate.update(
                    "DELETE FROM documents WHERE is_immutable = false");
            counts[4] = jdbcTemplate.update(
                    "DELETE FROM users WHERE is_immutable = false");
            counts[5] = jdbcTemplate.update(
                    "DELETE FROM role_hierarchy WHERE is_immutable = false");
            counts[6] = jdbcTemplate.update(
                    "DELETE FROM roles WHERE is_immutable = false");
        });

        roleHierarchyService.clearCache();
        log.info(
                "Showcase startup mutable cleanup completed: conversation_messages={}, conversations={}, "
                        + "vector_store={}, documents={}, users={}, role_hierarchy={}, roles={}",
                counts[0], counts[1], counts[2], counts[3], counts[4], counts[5], counts[6]);
    }
}
