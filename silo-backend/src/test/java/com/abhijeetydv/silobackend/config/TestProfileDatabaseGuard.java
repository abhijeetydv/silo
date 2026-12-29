package com.abhijeetydv.silobackend.config;

import org.springframework.context.ApplicationContextInitializer;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.Ordered;
import org.springframework.core.env.Environment;
import org.springframework.core.env.Profiles;

import java.net.URI;

/**
 * Global test-profile guard that validates {@code spring.datasource.url} before ApplicationContext
 * refresh and Hibernate schema initialization. Unconditionally rejects {@code silo_db}.
 */
public class TestProfileDatabaseGuard
        implements ApplicationContextInitializer<ConfigurableApplicationContext>, Ordered {

    static final String ALLOW_ISOLATED_DB_PROPERTY = "silo.test.allow-isolated-db";
    static final String ISOLATED_DB_NAME_PROPERTY = "silo.test.isolated-db-name";

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE;
    }

    @Override
    public void initialize(ConfigurableApplicationContext applicationContext) {
        Environment env = applicationContext.getEnvironment();
        if (!env.acceptsProfiles(Profiles.of("test"))) {
            return;
        }
        String resolvedUrl = env.getProperty("spring.datasource.url");
        boolean allowIsolated = Boolean.parseBoolean(env.getProperty(ALLOW_ISOLATED_DB_PROPERTY, "false"));
        String isolatedDbName = env.getProperty(ISOLATED_DB_NAME_PROPERTY);
        validateDatasourceUrl(resolvedUrl, allowIsolated, isolatedDbName);
    }

    static void validateDatasourceUrl(String url, boolean allowIsolated, String isolatedDbName) {
        String dbName = extractDatabaseName(url);

        if ("silo_db".equals(dbName)) {
            throw new IllegalStateException(
                    "ABORTING: Test profile refuses to connect to production/dev database 'silo_db'.");
        }

        if ("silo_test_db".equals(dbName)) {
            return;
        }

        if (allowIsolated
                && isolatedDbName != null
                && !isolatedDbName.isBlank()
                && !"silo_db".equals(isolatedDbName.trim())
                && isolatedDbName.trim().equals(dbName)) {
            return;
        }

        throw new IllegalStateException(
                "ABORTING: Test profile refuses to connect to database '" + dbName
                        + "'. Expected 'silo_test_db' or an explicitly approved isolated database.");
    }

    private static String extractDatabaseName(String url) {
        if (url == null || url.isBlank()) {
            throw new IllegalStateException(
                    "ABORTING: spring.datasource.url is missing under the 'test' profile.");
        }
        if (!url.startsWith("jdbc:postgresql://")) {
            throw new IllegalStateException(
                    "ABORTING: Unsupported or malformed datasource URL under the 'test' profile.");
        }
        URI uri;
        try {
            uri = URI.create(url.substring("jdbc:".length()));
        } catch (IllegalArgumentException ex) {
            throw new IllegalStateException(
                    "ABORTING: Malformed PostgreSQL JDBC URL under the 'test' profile.", ex);
        }
        if (uri.getHost() == null || uri.getHost().isBlank()) {
            throw new IllegalStateException(
                    "ABORTING: Malformed PostgreSQL JDBC URL (missing host) under the 'test' profile.");
        }
        String rawPath = uri.getPath();
        String dbName = (rawPath != null && rawPath.startsWith("/")) ? rawPath.substring(1) : rawPath;
        if (dbName == null || dbName.isBlank()) {
            throw new IllegalStateException(
                    "ABORTING: Missing database name in PostgreSQL JDBC URL under the 'test' profile.");
        }
        return dbName;
    }
}
