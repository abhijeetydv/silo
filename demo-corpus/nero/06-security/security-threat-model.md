---
title: "Security Threat Model"
document_id: "NERO-06-009"
access_role: "SECURITY"
tenant_id: "nero"
---

# Security Threat Model

## Purpose and Audience

This document identifies threats to Silo, the mitigations in place, and residual risks. Threats are fictional scenarios used for security analysis.

**Audience:** Security engineers.

**Access role:** SECURITY. Threat modelling.

## Threat Model Conventions

Threat scenarios marked **(fictional)** are simulations for analysis, not historical incidents.

## Threats and Mitigations

| # | Threat | Mitigation | Residual risk |
|---|---|---|---|
| T1 | An INTERN queries for ADMIN deployment procedures | Role filter `role IN (...)` applied at vector retrieval before the LLM | None by design; INTERN cannot retrieve ADMIN chunks |
| T2 | A user guesses another user's `chunkId` via the citation drawer | `getChunkById` checks `canAccess(callerRole, chunkRole)` | None by design |
| T3 | A stolen JWT is used after the user changes their password | `tokenVersion` mismatch invalidates the JWT | Token valid until expiration or version change |
| T4 | A temporary password is intercepted | 48h TTL, must-change-on-login, restricted session | Valid for up to 48h |
| T5 | A document contains a prompt-injection instruction | System prompt treats chunks as untrusted; four-outcome grounding | Residual: model may still be influenced |
| T6 | The LLM fabricates a citation | `buildAuthoritativeCitations` verifies chunkIds against retrieved set | Fabricated citations dropped |
| T7 | An admin deactivates the last admin account | Last-admin protection in `AdminUserService` and `RoleHierarchyService` | None by design |
| T8 | A non-admin role inherits from an admin role | `addEdge` rejects `!parent.isAdmin() && child.isAdmin()` | None by design |
| T9 | A cycle in the role hierarchy creates unexpected access | `isReachable` cycle check before edge insertion | None by design |
| T10 | Database credentials in `.env` are exposed | `.env` is gitignored; secrets externalized | Residual if `.env` is copied to an insecure location |

## Data Isolation

- Documents are isolated by role, not by tenant. `tenant_id` metadata exists but is not enforced.
- Conversations are owner-isolated (`findByIdAndUserId`).
- Users cannot read other users' conversations regardless of role.

## Authentication Gaps

- No MFA.
- No explicit token revocation list (revocation via `tokenVersion`).
- JWT expiration default 24 hours.
- No idle timeout.

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [authentication-and-jwt.md](./authentication-and-jwt.md) — JWT lifecycle.
- [authorization-and-access-control.md](./authorization-and-access-control.md) — Authorization.
- [document-access-enforcement.md](./document-access-enforcement.md) — Document access.
- [prompt-injection-defences.md](./prompt-injection-defences.md) — Prompt injection.
- [citation-authorization.md](./citation-authorization.md) — Citation authorization.
- [security-incident-response.md](./security-incident-response.md) — Incident response.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java`

---
*End of document. Classification: SECURITY — threat model. Scenarios are fictional simulations.*