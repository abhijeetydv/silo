---
title: "Silo User Personas and Workflows"
document_id: "NERO-01-003"
access_role: "PRODUCT"
tenant_id: "nero"
---

# Silo User Personas and Workflows

## Purpose and Audience

This document describes the fictional user personas who use Silo and the workflows they follow. Personas and department names are fictional organizational context used to explain role-based behavior; they are not represented in the Silo source code.

**Audience:** Product managers, designers, and engineers building or evaluating Silo features.

**Access role:** PRODUCT. Product-facing user experience information.

## Personas

| Persona | Silo role | Fictional department | Goals |
|---|---|---|---|
| Alex, new backend hire | INTERN | Engineering Onboarding & Enablement | Complete onboarding, learn local setup, find coding conventions |
| Sam, backend engineer | BACKEND | Backend Platform | Query internal API specs, debug staging issues, read service architecture |
| Riley, frontend engineer | FRONTEND | Frontend Platform | Find component conventions, understand API integration patterns |
| Jordan, DevOps engineer | DEVOPS | DevOps & SRE | Run PostgreSQL operations, follow deployment runbooks, check monitoring |
| Casey, security engineer | SECURITY | Product Security | Review JWT design, verify access-control policy, investigate threat events |
| Morgan, product manager | PRODUCT | Product Management | Review requirements, roadmap, and limitations |
| Taylor, support engineer | SUPPORT | Customer Support Engineering | Troubleshoot user issues, follow escalation procedures |
| Avery, administrator | ADMIN | Administrative Operations | Create accounts, manage roles, run admin operations |

## Workflows

### W1: New Hire Onboarding (INTERN)

1. Alex receives account credentials from an administrator (created via `POST /api/admin/users` with a temporary password valid 48 hours).
2. Alex signs in at the login page (`AuthForm`). Because `mustChangePassword=true`, the app redirects to `ChangePasswordForm`.
3. Alex sets a new password satisfying `PasswordPolicy`. `AuthService.changePassword` increments `tokenVersion`, invalidating the temporary-password JWT, and issues a fresh JWT.
4. Alex opens the Knowledge Base (`DocsPanel`) and sees only documents tagged INTERN (or roles reachable from INTERN in the DAG).
5. Alex asks Silo about local Docker setup. Retrieval is filtered to INTERN-authorized chunks; the answer cites source chunks.

### W2: Backend Engineer Querying an API (BACKEND)

1. Sam signs in with email and password. `POST /api/auth/login` returns a JWT carrying role `BACKEND`.
2. Sam asks, "What is the retry policy for the orders service API?" `ChatController` reads the role from `SecurityContextHolder`, never from the request body.
3. `ChatService.retrieveAuthorizedChunks` builds a filter `role IN ('INTERN','BACKEND')` (transitive closure from `RoleHierarchyService.getAccessibleRoleNames`).
4. The LLM receives only INTERN and BACKEND chunks. ADMIN-tagged deployment-runbook chunks never reach the model.
5. The answer includes citations. Sam opens a citation chip to inspect the exact chunk via `GET /api/docs/chunks/{chunkId}`, which re-checks role authorization.

### W3: Administrator Provisioning a User (ADMIN)

1. Avery signs in as ADMIN and opens the Admin panel (`AdminPanel`, users tab).
2. Avery creates a user via `POST /api/admin/users`. `AdminUserService` generates a temporary password, sets `mustChangePassword=true` and `tempPasswordExpiresAt` (now + 48h), `tokenVersion=0`.
3. The temporary password is shown once in a credential modal; it is not stored in plaintext and is not shown again after the dialog closes.
4. The new user signs in, is forced to change the password, and receives a normal JWT.

### W4: Document Upload (ADMIN only)

1. Avery uploads a Markdown file through `DocsPanel` (`POST /api/docs/upload` with `file` and optional `defaultRole`).
2. `DocumentService.upload` computes SHA-256; if content already exists, returns 409 Conflict.
3. Frontmatter `access_role` is validated against an active role; otherwise `defaultRole` is required.
4. `MarkdownRoleSplitter` splits by section headers, then token-chunks (500 tokens). Each chunk is tagged with the effective role and embedded.
5. Chunks are written to `vector_store`; a `DocumentRecord` is written to `documents`.

### W5: Role Hierarchy Change (ADMIN)

1. Avery adds an edge ENGINEERING → BACKEND via `POST /api/admin/roles/edges`.
2. `RoleHierarchyService.addEdge` acquires an advisory lock, checks both roles are active, rejects self-loops and duplicates, rejects cycles via `isReachable`, and rejects non-admin→admin edges.
3. On commit, `closureCache` is invalidated. Subsequent `getAccessibleRoleNames` calls recompute transitive access.

## Role Access Examples

Given a default hierarchy where ADMIN → BACKEND → INTERN (from migration V3):

| Caller role | Accessible document roles (transitive) |
|---|---|
| INTERN | INTERN |
| BACKEND | BACKEND, INTERN |
| ADMIN | ADMIN, BACKEND, INTERN |

Additional roles (ENGINEERING, FRONTEND, DEVOPS, SECURITY, PRODUCT, SUPPORT) exist in the role taxonomy but have no default edges in migration V3. Access for them is determined by edges added at runtime through the admin API.

## Related Documents

- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG semantics and transitive access.
- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md) — How documents become searchable chunks.
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md) — How questions become answers.
- [authentication-and-jwt.md](../06-security/authentication-and-jwt.md) — JWT lifecycle.
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md) — Temporary passwords and account activation.

## Source Paths

- `silo-frontend/src/App.jsx` — Navigation and auth state.
- `silo-frontend/src/components/AuthForm.jsx` — Login.
- `silo-frontend/src/components/ChangePasswordForm.jsx` — Mandatory password change.
- `silo-frontend/src/components/ChatPanel.jsx` — Chat workflow.
- `silo-frontend/src/components/DocsPanel.jsx` — Document upload/list/delete.
- `silo-frontend/src/components/AdminUsersPanel.jsx` — User administration UI.
- `silo-frontend/src/components/AdminRolesPanel.jsx` — Role and hierarchy UI.
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`

---
*End of document. Classification: PRODUCT — user experience. Personas are fictional organizational context.*