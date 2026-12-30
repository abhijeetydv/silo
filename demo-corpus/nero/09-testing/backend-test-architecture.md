---
title: "Backend Test Architecture"
document_id: "NERO-09-002"
access_role: "BACKEND"
tenant_id: "nero"
---

# Backend Test Architecture

## Purpose and Audience

This document describes the structure and conventions of Silo's backend tests.

**Audience:** Backend engineers writing and maintaining tests.

**Access role:** BACKEND. Backend test detail.

## Test Categories

### Unit Tests (Mockito, no Spring context)

| Test | What it verifies |
|---|---|
| `RoleHierarchyServiceTest` | DAG transitive access, cycle prevention, edge validation, safety checks |
| `JwtServiceTest` | JWT issuance, parsing, principal extraction |
| `TemporaryPasswordGeneratorTest` | 16-char passwords satisfying `PasswordPolicy`, unambiguous characters |
| `PasswordPolicy` (via generator test) | Length, character classes, whitespace rejection |
| `MarkdownFrontmatterParserTest` | Frontmatter parsing, `access_role` validation, `allowed_roles` rejection |
| `MarkdownRoleSplitterTest` | Section splitting, token chunking, metadata |
| `AnswerEvaluationMetricsTest` | Answer evaluation metrics |
| `SiloBackendApplicationTests` | Application context loads |

### Controller Tests (MockMvc)

| Test | What it verifies |
|---|---|
| `AuthControllerTest` | Login and change-password behavior |
| `AuthM4SecurityTest` | Security behavior |
| `ChatAndChunkControllerTest` | Chat and chunk endpoints |
| `ChatControllerStreamSecurityTest` | Stream security |
| `ChatControllerTomcatStreamIntegrationTest` | Tomcat streaming integration |
| `ConversationPersistenceTest` | Conversation persistence |
| `DocumentControllerTest` | Document upload/list/delete/chunk |
| `AdminRoleControllerTest` | Role management |
| `AdminUserLifecycleControllerTest` | User lifecycle |
| `AdminUserRoleManagementTest` | User role management |

### Integration Tests (`@SpringBootTest`, `@ActiveProfiles("test")`)

| Test | What it verifies |
|---|---|
| `PgVectorRoleIsolationIntegrationTest` | Role isolation at vector retrieval |
| `AccountLifecyclePostgreSqlIntegrationTest` | Account lifecycle against PostgreSQL |
| `TemporaryPasswordPostgreSqlIntegrationTest` | Temporary password lifecycle |
| `RoleHierarchyPostgreSqlIntegrationTest` | Role hierarchy against PostgreSQL |
| `DocumentIngestionReliabilityIntegrationTest` | Ingestion reliability |
| `RetrievalEvaluationIntegrationTest` | Retrieval evaluation |
| `LiveRetrievalEvaluationIntegrationTest` | Live retrieval evaluation |
| `LiveThresholdOptimizationIntegrationTest` | Threshold optimization |
| `AnswerEvaluationIntegrationTest` | Answer evaluation |
| `LiveAnswerEvaluationIntegrationTest` | Live answer evaluation |
| `NexoraCorpusEvaluationIntegrationTest` | Nexora corpus evaluation |
| `NexoraCorpusIngestionRunnerTest` | Ingestion runner |
| `NexoraDatabaseGuardTest` | Database guard |
| `PromptInjectionFixtureTest` | Prompt injection resistance |

## Test Database Guard

`TestProfileDatabaseGuard` (an `ApplicationContextInitializer` with `Ordered.HIGHEST_PRECEDENCE`):
- Active only under the `test` profile.
- Aborts if `spring.datasource.url` resolves to `silo_db`.
- Allows `silo_test_db` or an explicitly approved isolated database.

## Test Configuration

`silo-backend/src/test/resources/application-test.properties`:
- Datasource: `silo_test_db` (credentials from `.env`).
- `ddl-auto=validate`, `pgvector.initialize-schema=false`, `flyway.clean-disabled=true`.

## Related Documents

- [testing-strategy.md](./testing-strategy.md)
- [integration-testing.md](./integration-testing.md)
- [security-testing.md](./security-testing.md)
- [rag-evaluation.md](./rag-evaluation.md)
- [test-database-safety.md](./test-database-safety.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/` (all test classes)
- `silo-backend/src/test/resources/application-test.properties`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`
- `silo-backend/src/test/resources/META-INF/spring.factories`

---
*End of document. Classification: BACKEND — backend test architecture.*