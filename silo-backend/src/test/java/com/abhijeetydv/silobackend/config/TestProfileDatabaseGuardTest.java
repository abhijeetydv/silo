package com.abhijeetydv.silobackend.config;

import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.mock.env.MockEnvironment;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit tests for {@link TestProfileDatabaseGuard} without starting Spring Boot or connecting to PostgreSQL.
 */
class TestProfileDatabaseGuardTest {

    @Test
    void rejectsSiloDbUnconditionallyEvenWhenIsolatedDbIsEnabled() {
        IllegalStateException standardEx = assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl(
                        "jdbc:postgresql://localhost:5432/silo_db", false, null));
        assertTrue(standardEx.getMessage().contains("silo_db"));

        IllegalStateException isolatedEx = assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl(
                        "jdbc:postgresql://localhost:5432/silo_db", true, "silo_db"));
        assertTrue(isolatedEx.getMessage().contains("silo_db"));
    }

    @Test
    void acceptsSiloTestDbUnderTestProfile() {
        assertDoesNotThrow(() -> TestProfileDatabaseGuard.validateDatasourceUrl(
                "jdbc:postgresql://localhost:5432/silo_test_db", false, null));
        assertDoesNotThrow(() -> TestProfileDatabaseGuard.validateDatasourceUrl(
                "jdbc:postgresql://localhost:5432/silo_test_db?sslmode=disable", false, null));
    }

    @Test
    void acceptsIsolatedTemporaryDatabaseOnlyUnderExplicitConfiguration() {
        String tmpUrl = "jdbc:postgresql://localhost:5432/silo_suite_tmp_123_db";

        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl(tmpUrl, false, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl(tmpUrl, true, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl(tmpUrl, true, "other_tmp_db"));

        assertDoesNotThrow(() -> TestProfileDatabaseGuard.validateDatasourceUrl(
                tmpUrl, true, "silo_suite_tmp_123_db"));
    }

    @Test
    void failsClosedOnMissingOrMalformedUrls() {
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl(null, false, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl("   ", false, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl("not-a-jdbc-url", false, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl("jdbc:postgresql://", false, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl("jdbc:postgresql://localhost:5432", false, null));
        assertThrows(IllegalStateException.class,
                () -> TestProfileDatabaseGuard.validateDatasourceUrl("jdbc:postgresql://localhost:5432/", false, null));
    }

    @Test
    void rejectsSiloDbBeforeRefreshWhenTestProfileIsActive() {
        MockEnvironment env = new MockEnvironment()
                .withProperty("spring.datasource.url", "jdbc:postgresql://localhost:5432/silo_db");
        env.setActiveProfiles("test");

        try (GenericApplicationContext ctx = new GenericApplicationContext()) {
            ctx.setEnvironment(env);
            TestProfileDatabaseGuard guard = new TestProfileDatabaseGuard();
            IllegalStateException ex = assertThrows(IllegalStateException.class,
                    () -> guard.initialize(ctx));
            assertTrue(ex.getMessage().contains("silo_db"));
        }
    }
}
