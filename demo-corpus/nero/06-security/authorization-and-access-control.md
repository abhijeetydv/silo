---
title: "Authorization and Access Control"
document_id: "NERO-06-003"
access_role: "SECURITY"
tenant_id: "nero"
---

# Authorization and Access Control

## Purpose and Audience

This document describes how Silo decides what an authenticated user may access: endpoint-level rules, document-level filtering, citation-level checks, and the admin authority/document-visibility separation.

**Audience:** Security engineers.

**Access role:** SECURITY. Authorization internals.

## Authorization Layers

| Layer | Enforced by | Scope |
|---|---|---|
| Endpoint access | `SecurityConfig.authorizeHttpRequests` | Which URLs a role may call |
| Document retrieval | `ChatService.retrieveAuthorizedChunks` | Which vector chunks reach the LLM |
| Citation inspection | `DocumentService.getChunkById` | Whether a chunk's full text may be viewed |
| Document listing | `DocumentService.listAccessible` | Which documents appear in the knowledge base |

## Endpoint-Level Rules

| Pattern | Method | Required |
|---|---|---|
| `/api/auth/login` | POST | permitAll |
| `/error` | any | permitAll |
| `/api/admin/**` | any | `hasRole("ADMIN")` |
| `/api/docs/upload` | POST | `hasRole("ADMIN")` |
| `/api/docs/**` | DELETE | `hasRole("ADMIN")` |
| any other | any | authenticated |

`ROLE_ADMIN` is granted by `JwtAuthFilter` only when `role.isAdmin()`.

## Document-Level Access

`RoleHierarchyService.getAccessibleRoleNames(callerRole)` computes the transitive set of roles readable by the caller (BFS through PARENT → CHILD edges, active roles only). Retrieval uses `role IN (<accessible roles>)`; an empty set short-circuits to no results.

## Administrative Authority vs Document Visibility

- `is_admin=true` → `ROLE_ADMIN` authority → `/api/admin/**` endpoints.
- Document visibility → only via the role DAG. ADMIN sees only documents tagged to roles reachable from ADMIN.

An admin with no outgoing edges sees only ADMIN-tagged documents.

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG.
- [document-access-enforcement.md](./document-access-enforcement.md) — Document access detail.
- [citation-authorization.md](./citation-authorization.md) — Citation access.
- [role-hierarchy-security.md](./role-hierarchy-security.md) — Role hierarchy security.
- [authorization-architecture.md](../02-architecture/authorization-architecture.md) — Authorization architecture.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`

---
*End of document. Classification: SECURITY — authorization.*