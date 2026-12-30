---
title: "Test Database Safety"
document_id: "NERO-09-009"
access_role: "BACKEND"
tenant_id: "nero"
---

# Test Database Safety

## Purpose and Audience

This document describes the guard that prevents Silo tests from accidentally operating on the production/development database `silo_db`.

**Audience:** Backend and DevOps engineers.

**Access role:** BACKEND. Test infrastructure safety.

## The Guard: TestProfileDatabaseGuard

`silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`:
- Implements `ApplicationContextInitializer` with `Ordered.HIGHEST_PRECEDENCE`.
- Active only under the `test` Spring profile.
- Reads `spring.datasource.url` and extracts the database name.
- Aborts (throws `IllegalStateException`) if the database is `silo_db`.
- Allows `silo_test_db` or an explicitly approved isolated database via `silo.test.allow-isolated-db` / `silo.test.isolated-db-name`.

## Test Datasource

`silo-backend/src/test/resources/application-test.properties`:
- `spring.datasource.url=${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}`.
- Credentials from `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD`.

## Purpose

Prevent accidental data modification or schema changes to `silo_db` during test runs. Integration tests may create/modify/delete data; they must do so only in `silo_test_db`.

## Related Documents

- [testing-strategy.md](./testing-strategy.md)
- [backend-test-architecture.md](./backend-test-architecture.md)
- [integration-testing.md](./integration-testing.md)
- [database-migration-workflow.md](../08-engineering-workflows/database-migration-workflow.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuardTest.java`
- `silo-backend/src/test/resources/application-test.properties`
- `docker/init-dbs.sql` (creates `silo_test_db`)

---
*End of document. Classification: BACKEND — test database safety.*