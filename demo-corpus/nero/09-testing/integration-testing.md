---
title: "Integration Testing"
document_id: "NERO-09-004"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Integration Testing

## Purpose and Audience

This document describes Silo's integration tests: what they cover, how they run, and the database they use.

**Audience:** Engineers running integration tests.

**Access role:** ENGINEERING. Cross-team testing.

## Test Database

Integration tests run against `silo_test_db` (created by `docker/init-dbs.sql`). The `TestProfileDatabaseGuard` aborts any test Spring context whose datasource URL resolves to `silo_db`.

## Integration Test Inventory

| Test | Scope |
|---|---|
| `PgVectorRoleIsolationIntegrationTest` | Role isolation at vector retrieval (deterministic embeddings) |
| `AccountLifecyclePostgreSqlIntegrationTest` | Account lifecycle against PostgreSQL |
| `TemporaryPasswordPostgreSqlIntegrationTest` | Temporary password lifecycle |
| `RoleHierarchyPostgreSqlIntegrationTest` | Role hierarchy against PostgreSQL |
| `DocumentIngestionReliabilityIntegrationTest` | Ingestion reliability |
| `ConversationPersistenceTest` | Conversation persistence |
| `ChatControllerTomcatStreamIntegrationTest` | Tomcat streaming integration |
| `RetrievalEvaluationIntegrationTest` | Retrieval evaluation |
| `LiveRetrievalEvaluationIntegrationTest` | Live retrieval evaluation |
| `LiveThresholdOptimizationIntegrationTest` | Threshold optimization |
| `AnswerEvaluationIntegrationTest` | Answer evaluation |
| `LiveAnswerEvaluationIntegrationTest` | Live answer evaluation |
| `NexoraCorpusEvaluationIntegrationTest` | Nexora corpus evaluation |
| `NexoraCorpusIngestionRunnerTest` | Ingestion runner |
| `NexoraDatabaseGuardTest` | Database guard |

## Running Integration Tests

```bash
cd silo-backend
./mvnw test
```

Tests use the `test` Spring profile and `application-test.properties`.

## Related Documents

- [testing-strategy.md](./testing-strategy.md)
- [backend-test-architecture.md](./backend-test-architecture.md)
- [test-database-safety.md](./test-database-safety.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/` (`*IntegrationTest.java`, `*Test.java`)
- `silo-backend/src/test/resources/application-test.properties`

---
*End of document. Classification: ENGINEERING — integration testing.*