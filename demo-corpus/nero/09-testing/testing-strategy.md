---
title: "Testing Strategy"
document_id: "NERO-09-001"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Testing Strategy

## Purpose and Audience

This document describes Silo's overall testing strategy: what is tested, how tests are organized, and what remains untested.

**Audience:** Engineers and quality stakeholders.

**Access role:** ENGINEERING. Cross-team testing strategy.

## Test Layers

| Layer | Purpose | Examples |
|---|---|---|
| Unit | Isolated service logic with Mockito | `RoleHierarchyServiceTest`, `JwtServiceTest`, `TemporaryPasswordGeneratorTest` |
| Controller | HTTP endpoint behavior with MockMvc | `AuthControllerTest`, `DocumentControllerTest`, `ChatAndChunkControllerTest` |
| Integration | Full Spring context against `silo_test_db` | `PgVectorRoleIsolationIntegrationTest`, `AccountLifecyclePostgreSqlIntegrationTest` |
| Evaluation | RAG retrieval and answer quality | `RetrievalEvaluationIntegrationTest`, `AnswerEvaluationIntegrationTest` |

## Test Database Safety

All integration tests use `silo_test_db`, never `silo_db`. The `TestProfileDatabaseGuard` aborts any test Spring context whose datasource URL resolves to `silo_db`.

See [test-database-safety.md](./test-database-safety.md).

## What Is Tested

- Role hierarchy DAG: transitive access, cycle prevention, admin boundary, safety checks.
- Authentication: JWT issuance/parsing, restricted sessions, login validation.
- Password policy and temporary password generation.
- Document ingestion: frontmatter parsing, markdown splitting, deduplication, replacement.
- RAG chat: role isolation at retrieval, citation verification, insufficient-context handling.
- Streaming: SSE stream, metadata trailer, stream security.
- Conversation persistence: owner isolation, message persistence.
- Account lifecycle: create, reset, activate/deactivate, delete, last-admin protection.
- Security: prompt injection fixtures, stream security.

## What Is Not Tested

- **No frontend tests.** The `silo-frontend/` directory has no test suite.
- **No load/performance tests.**
- **No production deployment tests.**
- **No formal coverage thresholds.** Coverage percentages are not tracked or reported.

## Test Metrics

No passing test counts, benchmark results, or coverage percentages are reported in this document. Test results are obtained by running `./mvnw test` locally.

## Related Documents

- [backend-test-architecture.md](./backend-test-architecture.md)
- [frontend-test-strategy.md](./frontend-test-strategy.md)
- [integration-testing.md](./integration-testing.md)
- [security-testing.md](./security-testing.md)
- [rag-evaluation.md](./rag-evaluation.md)
- [retrieval-evaluation.md](./retrieval-evaluation.md)
- [answer-quality-evaluation.md](./answer-quality-evaluation.md)
- [test-database-safety.md](./test-database-safety.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/`
- `silo-backend/src/test/resources/application-test.properties`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`

---
*End of document. Classification: ENGINEERING — testing strategy.*