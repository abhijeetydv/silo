---
title: "Security Testing"
document_id: "NERO-09-005"
access_role: "SECURITY"
tenant_id: "nero"
---

# Security Testing

## Purpose and Audience

This document describes Silo's security-relevant tests: authentication, authorization, role isolation, and prompt injection.

**Audience:** Security engineers.

**Access role:** SECURITY. Security testing.

## Security Test Inventory

| Test | What it verifies |
|---|---|
| `AuthM4SecurityTest` | Authentication security behavior |
| `ChatControllerStreamSecurityTest` | Stream security (authentication on SSE) |
| `PgVectorRoleIsolationIntegrationTest` | Cross-role retrieval isolation (INTERN/BACKEND/ADMIN chunks) |
| `PromptInjectionFixtureTest` | Prompt injection resistance |
| `RoleHierarchyServiceTest` | Cycle prevention, admin boundary, safety checks |
| `RoleHierarchyPostgreSqlIntegrationTest` | Role hierarchy persistence |
| `TemporaryPasswordPostgreSqlIntegrationTest` | Temporary password lifecycle |
| `AccountLifecyclePostgreSqlIntegrationTest` | Account deactivation/reactivation, last admin |

## What Is Verified

- JWT validation and restricted sessions.
- Role-based retrieval isolation (unauthorized chunks never reach the LLM).
- Chunk inspection authorization (403 for unauthorized chunk access).
- Role hierarchy integrity (no cycles, no non-admin→admin edges).
- Last-admin protection.
- Prompt injection resistance (via fixture test).

## What Is Not Tested

- No penetration testing.
- No MFA (not implemented).
- No TLS testing (not configured).
- No formal security regression suite beyond the listed tests.

## Related Documents

- [security-overview.md](../06-security/security-overview.md)
- [security-threat-model.md](../06-security/security-threat-model.md)
- [prompt-injection-defences.md](../06-security/prompt-injection-defences.md)
- [document-access-enforcement.md](../06-security/document-access-enforcement.md)
- [citation-authorization.md](../06-security/citation-authorization.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/controller/AuthM4SecurityTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/controller/ChatControllerStreamSecurityTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/PgVectorRoleIsolationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/PromptInjectionFixtureTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/RoleHierarchyServiceTest.java`
- `silo-backend/src/test/resources/eval/docs/prompt-injection-fixture.md`

---
*End of document. Classification: SECURITY — security testing.*