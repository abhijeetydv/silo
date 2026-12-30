---
title: "Silo Security Overview"
document_id: "NERO-06-001"
access_role: "SECURITY"
tenant_id: "nero"
---

# Silo Security Overview

## Purpose and Audience

This document gives a high-level view of Silo's security model: authentication, authorization, data isolation, and the trust boundaries engineers should understand.

**Audience:** Security engineers and anyone responsible for Silo's security posture.

**Access role:** SECURITY. Security model overview.

## Security Model Summary

Silo enforces role-based access at every layer:

1. **Authentication:** Stateless HS256 JWTs carrying email, role, token version, and a restricted flag. Validated on every request by `JwtAuthFilter`.
2. **Authorization:** Endpoint-level role rules (`SecurityConfig`) plus document-level role filtering at the vector store (`ChatService`) and chunk inspection (`DocumentService.getChunkById`).
3. **Role hierarchy:** A directed acyclic graph where edge PARENT → CHILD means PARENT can read CHILD's documents. Access is transitive. Multiple parents allowed. No admin document-visibility bypass.
4. **Administrative authority:** `RoleEntity.is_admin=true` grants `/api/admin/**` API access only; it is separate from document visibility.
5. **Session invalidation:** `tokenVersion` on the `User` record is incremented on password change, reset, role change, and deactivation, invalidating all prior JWTs.
6. **RAG safety:** Retrieved chunks are role-filtered before reaching the LLM; the system prompt treats retrieved data as untrusted and forbids prompt-injection compliance; citations are verified against retrieved chunks.
7. **Account lifecycle:** Temporary passwords (48h TTL, must-change-on-login), account activation/deactivation, last-admin protection.

## Authentication vs Authorization

| Concept | Question answered | Where enforced |
|---|---|---|
| Authentication | Who is the caller? | `JwtAuthFilter`, `JwtService`, `AuthService` |
| Authorization | What may the caller read/do? | `SecurityConfig` (endpoints), `RoleHierarchyService` (documents), `DocumentService` (chunks) |

Authentication is a prerequisite for authorization; an unauthenticated request never reaches document-level checks.

## Role Taxonomy

Flyway migration V3 seeds three roles (`INTERN`, `BACKEND`, `ADMIN`, with `ADMIN` having `is_admin=true`). Roles and their `isAdmin` flag are dynamically managed via `/api/admin/roles`, allowing custom roles and additional administrative roles. By convention, Nero's demo corpus uses nine roles: `INTERN`, `ENGINEERING`, `BACKEND`, `FRONTEND`, `DEVOPS`, `SECURITY`, `PRODUCT`, `SUPPORT`, `ADMIN`.

## Default Hierarchy (Migration V3)

Edges seeded: ADMIN → BACKEND, BACKEND → INTERN.

Transitive access:
| Role | Can read documents tagged |
|---|---|
| INTERN | INTERN |
| BACKEND | BACKEND, INTERN |
| ADMIN | ADMIN, BACKEND, INTERN |

## Trust Boundaries

| Boundary | Trust assumption | Enforcement |
|---|---|---|
| Browser → Backend | JWT bearer token is unforgeable without `JWT_SECRET` | HS256 signature verification |
| Backend → LLM | Retrieved chunks may contain malicious instructions | System prompt treats chunks as untrusted |
| LLM → Backend | LLM-provided citations may be fabricated | `buildAuthoritativeCitations` verifies chunkIds |
| Caller → Chunk | Knowing a `chunkId` does not imply read access | Role check on `GET /api/docs/chunks/{chunkId}` |
| Admin → All documents | `is_admin` does not imply document visibility | Role DAG only |

## What Silo Does Not Guarantee

- **No MFA:** Single-factor password authentication only.
- **No explicit token revocation:** Revocation is implicit via `tokenVersion` and expiration.
- **No TLS configuration:** The repository configures HTTP; TLS termination is out of scope.
- **No row-level security:** Role enforcement is application-layer, not database-enforced.
- **No tenant isolation:** `tenant_id` metadata exists but is not enforced.
- **No deterministic LLM output:** Answers are model-generated; citations are verified, prose is not guaranteed verbatim.

## Related Documents

- [authentication-and-jwt.md](./authentication-and-jwt.md) — JWT lifecycle.
- [authorization-and-access-control.md](./authorization-and-access-control.md) — Authorization.
- [document-access-enforcement.md](./document-access-enforcement.md) — Document access filtering.
- [role-hierarchy-security.md](./role-hierarchy-security.md) — Role hierarchy security.
- [password-and-account-lifecycle.md](./password-and-account-lifecycle.md) — Account lifecycle.
- [prompt-injection-defences.md](./prompt-injection-defences.md) — LLM prompt injection.
- [citation-authorization.md](./citation-authorization.md) — Citation access validation.
- [security-threat-model.md](./security-threat-model.md) — Threat model.
- [security-incident-response.md](./security-incident-response.md) — Incident response.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`

---
*End of document. Classification: SECURITY — security overview.*