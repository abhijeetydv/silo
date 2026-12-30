---
title: "Authorization Architecture"
document_id: "NERO-02-008"
access_role: "SECURITY"
tenant_id: "nero"
---

# Authorization Architecture

## Purpose and Audience

This document describes how Silo authorizes access: endpoint-level role rules, document-level role filtering, citation-level access checks, and the separation between administrative authority and document visibility.

**Audience:** Security engineers and backend engineers.

**Access role:** SECURITY. Authorization internals.

## Authorization vs Authentication

Authentication (who you are) is covered in [authentication-architecture.md](./authentication-architecture.md). Authorization (what you may do/read) is covered here.

## Authorization Layers

Silo enforces authorization at three layers:

| Layer | Mechanism | Enforced by |
|---|---|---|
| Endpoint access | Spring Security `authorizeHttpRequests` | `SecurityConfig` |
| Document retrieval | Role filter on `VectorStoreDocumentRetriever` | `ChatService.retrieveAuthorizedChunks` |
| Citation inspection | Role check on `GET /api/docs/chunks/{chunkId}` | `DocumentService.getChunkById` |

## Layer 1: Endpoint-Level Authorization

`SecurityConfig.authorizeHttpRequests`:

| Endpoint pattern | Method | Required role |
|---|---|---|
| `/api/auth/login` | POST | permitAll (no authentication) |
| `/error` | any | permitAll |
| `/api/admin/**` | any | `hasRole("ADMIN")` |
| `/api/docs/upload` | POST | `hasRole("ADMIN")` |
| `/api/docs/**` | DELETE | `hasRole("ADMIN")` |
| any other request | any | `authenticated` |

Notes:
- `hasRole("ADMIN")` in Spring Security means the principal has the authority `ROLE_ADMIN`. `JwtAuthFilter` adds `ROLE_ADMIN` only when `role.isAdmin()` is true.
- `GET /api/docs`, `GET /api/docs/chunks/{chunkId}`, `POST /api/chat`, `POST /api/chat/stream`, `GET /api/conversations/*` require only an authenticated principal (any valid role). Document-level filtering happens in the service layer.
- `POST /api/auth/change-password` is reachable by authenticated principals, including restricted (temporary-password) principals.

## Layer 2: Document-Level Access (Retrieval)

`ChatService.retrieveAuthorizedChunks(question, callerRole)`:
1. Calls `roleHierarchyService.getAccessibleRoleNames(callerRole)`.
2. `getAccessibleRoleNames` performs a BFS from the caller's role through `role_hierarchy` edges (PARENT → CHILD), considering only active roles, and returns the transitive set including the caller's own role.
3. If the set is empty, returns no chunks (no vector query issued).
4. Builds `Filter.Expression`: `role IN (<accessible roles>)` or `role = "__NO_ACCESS__"` if empty.
5. `VectorStoreDocumentRetriever` applies the filter during the HNSW cosine search in PostgreSQL.

This means a caller can only retrieve chunks whose `role` metadata is in their accessible set. Chunks tagged with roles outside that set never reach the LLM.

## Layer 3: Citation-Level Access (Chunk Inspection)

`DocumentService.getChunkById(chunkId, callerRole)`:
1. Queries `vector_store` directly via `JdbcTemplate` for the chunk by ID.
2. Parses the chunk's `metadata` JSON and reads the `role` field (defaults to `"ADMIN"` if missing).
3. Calls `roleHierarchyService.canAccess(callerRole, chunkRole)`.
4. If the caller cannot access the chunk's role → HTTP 403 "Not authorized to access this chunk".
5. Otherwise returns `ChunkDetailResponse` with content and metadata.

This is the IDOR guard: knowing a `chunkId` is not sufficient; the caller's role must authorize the chunk's role.

## Document Listing Access

`DocumentService.listAccessible(callerRole)`:
1. Computes accessible roles via `getAccessibleRoleNames(callerRole)`.
2. Queries `documentRepository.findByDefaultRoleNameInOrderByCreatedAtDesc(accessibleRoles)`.
3. Returns only documents whose `default_role` is in the accessible set.

## Administrative Authority vs Document Visibility

This is a critical distinction in Silo's model:

- **Administrative authority** (`RoleEntity.is_admin = true`) grants access to `/api/admin/**` endpoints (user management, role management) via `SecurityConfig.hasRole("ADMIN")`.
- **Document visibility** is governed entirely by the role DAG (`getAccessibleRoleNames`). `is_admin` does **not** confer document-read access.

Concretely:
- An ADMIN user whose role has no outgoing hierarchy edges can access only documents tagged ADMIN (its own role), not INTERN or BACKEND documents, unless edges exist.
- ADMIN's document access must be explicitly represented through hierarchy edges (e.g., the default V3 edges ADMIN → BACKEND → INTERN give ADMIN transitive access to all three).
- A non-admin role can never be granted access to an admin role's documents (`RoleHierarchyService.addEdge` rejects `!parent.isAdmin() && child.isAdmin()`).

## Role Hierarchy (DAG)

The role hierarchy is a directed acyclic graph stored in `role_hierarchy(parent_role_id, child_role_id)`:
- Edge PARENT → CHILD means PARENT can read documents assigned to CHILD.
- Access is transitive: if A → B and B → C, then A can read C's documents.
- Multiple parents are permitted.
- Cycles are prevented (`isReachable` check before adding an edge).
- Self-loops are prevented (database check constraint and application check).
- Only active roles participate in access computation.
- Non-admin roles cannot inherit from admin roles.
- `getAccessibleRoleNames` results are cached in `closureCache` (ConcurrentHashMap) and invalidated after write transactions commit.

See [role-hierarchy-design.md](./role-hierarchy-design.md) for the full design.

## Default Hierarchy (Migration V3)

Migration `V3__dynamic_roles_and_hierarchy.sql` inserts:
- Roles: INTERN, BACKEND, ADMIN (ADMIN with `is_admin=true`).
- Edges: ADMIN → BACKEND, BACKEND → INTERN.

Transitive access from the default hierarchy:
| Role | Accessible document roles |
|---|---|
| INTERN | INTERN |
| BACKEND | BACKEND, INTERN |
| ADMIN | ADMIN, BACKEND, INTERN |

Additional roles (ENGINEERING, FRONTEND, DEVOPS, SECURITY, PRODUCT, SUPPORT) exist in the role taxonomy but have no default edges; their access is defined by edges added at runtime through the admin API.

## Related Documents

- [role-hierarchy-design.md](./role-hierarchy-design.md) — Role DAG design detail.
- [authentication-architecture.md](./authentication-architecture.md) — Authentication (prerequisite for authorization).
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Document access enforcement.
- [citation-authorization.md](../06-security/citation-authorization.md) — Citation access validation.
- [role-hierarchy-security.md](../06-security/role-hierarchy-security.md) — Role hierarchy security.
- [admin-role-api.md](../03-backend/admin-role-api.md) — Role management endpoints.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java` (retrieveAuthorizedChunks, buildRoleFilter)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java` (listAccessible, getChunkById)
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/resources/db/migration/V3__dynamic_roles_and_hierarchy.sql`

---
*End of document. Classification: SECURITY — authorization internals.*