---
title: "Testing Guidelines"
document_id: "NERO-08-005"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Testing Guidelines

## Purpose and Audience

This document describes Silo's testing approach: test types, where tests live, and how they are run.

**Audience:** Engineers writing and running tests.

**Access role:** ENGINEERING. Testing process.

## Test Types

| Type | Location | Example |
|---|---|---|
| Unit | `src/test/java/.../service/*Test.java` | `RoleHierarchyServiceTest`, `JwtServiceTest` |
| Integration | `src/test/java/.../service/*IntegrationTest.java` | `PgVectorRoleIsolationIntegrationTest` |
| Controller | `src/test/java/.../controller/*Test.java` | `AuthControllerTest`, `DocumentControllerTest` |

## Test Database Safety

Tests run against `silo_test_db`. The `TestProfileDatabaseGuard` aborts any test Spring context whose datasource URL resolves to `silo_db`. Never configure tests to point at `silo_db`.

## Running Tests

```bash
cd silo-backend
./mvnw test
```

## What Is Tested

- Role hierarchy DAG (cycles, transitive access, admin boundary).
- JWT issuance, parsing, and restricted sessions.
- Password policy and temporary password generation.
- Document ingestion (frontmatter, chunking, dedup, replacement).
- Chat retrieval (role isolation, citations, insufficient context).
- Streaming (SSE, metadata trailer).
- Conversation persistence (owner isolation).
- Account lifecycle (create, reset, deactivate, delete, last admin).
- Frontend: no test suite is present in the repository.

## What Is Not Tested

- No frontend unit or integration tests exist.
- No production deployment or load tests.
- No formal test coverage thresholds are enforced.

## Related Documents

- [testing-strategy.md](../09-testing/testing-strategy.md)
- [backend-test-architecture.md](../09-testing/backend-test-architecture.md)
- [frontend-test-strategy.md](../09-testing/frontend-test-strategy.md)
- [test-database-safety.md](../09-testing/test-database-safety.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/` — all tests
- `silo-backend/src/test/resources/application-test.properties`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`

---
*End of document. Classification: ENGINEERING — testing guidelines.*