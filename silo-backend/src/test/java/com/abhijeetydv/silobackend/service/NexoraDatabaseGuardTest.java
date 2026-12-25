package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.service.NexoraCorpusEvaluationIntegrationTest.TargetDatabaseGuardInitializer;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.core.env.MapPropertySource;
import org.springframework.mock.env.MockEnvironment;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Isolated unit tests for TargetDatabaseGuardInitializer without starting Spring Boot or connecting to PostgreSQL.
 */
class NexoraDatabaseGuardTest {

    @Test
    void acceptsValidSiloTestDbUrl() {
        assertDoesNotThrow(() -> TargetDatabaseGuardInitializer.validateDatasourceUrl(
                "jdbc:postgresql://localhost:5432/silo_test_db"));
        assertDoesNotThrow(() -> TargetDatabaseGuardInitializer.validateDatasourceUrl(
                "jdbc:postgresql://localhost:5432/silo_test_db?sslmode=disable"));
    }

    @Test
    void rejectsSiloDbAndOtherDatabaseNames() {
        IllegalStateException siloDbEx = assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl(
                        "jdbc:postgresql://localhost:5432/silo_db"));
        assertTrue(siloDbEx.getMessage().contains("silo_db"));

        IllegalStateException otherEx = assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl(
                        "jdbc:postgresql://localhost:5432/prod_db"));
        assertTrue(otherEx.getMessage().contains("prod_db"));
    }

    @Test
    void rejectsMissingMalformedAndDbLessUrls() {
        assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl(null));
        assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl("   "));
        assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl("not-a-jdbc-url"));
        assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl("jdbc:postgresql://"));
        assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl("jdbc:postgresql://localhost:5432"));
        assertThrows(IllegalStateException.class,
                () -> TargetDatabaseGuardInitializer.validateDatasourceUrl("jdbc:postgresql://localhost:5432/"));
    }

    @Test
    void rejectsEnvironmentOverridePointingToSiloDbBeforeRefresh() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("SPRING_TEST_DATASOURCE_URL", "jdbc:postgresql://localhost:5432/silo_db");
        env.getPropertySources().addFirst(new MapPropertySource("testProps", Map.of(
                "spring.datasource.url", "${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}"
        )));

        try (GenericApplicationContext ctx = new GenericApplicationContext()) {
            ctx.setEnvironment(env);
            TargetDatabaseGuardInitializer initializer = new TargetDatabaseGuardInitializer();
            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> initializer.initialize(ctx));
            assertTrue(ex.getMessage().contains("silo_db"));
        }
    }
}
