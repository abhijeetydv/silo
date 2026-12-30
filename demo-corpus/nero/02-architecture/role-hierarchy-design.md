---
title: "Role Hierarchy Design"
document_id: "NERO-02-009"
access_role: "SECURITY"
tenant_id: "nero"
---

# Role Hierarchy Design

## Purpose and Audience

This document describes the role hierarchy: the DAG model, transitive access algorithm, edge validation, cycle prevention, role activation, administrative authority, and how access is computed at runtime.

**Audience:** Security engineers, backend engineers, and administrators managing roles.

**Access role:** SECURITY. Access-control design detail.

## Role Taxonomy

Flyway migration V3 seeds three roles: `INTERN`, `BACKEND`, and `ADMIN` (with `ADMIN` having `is_admin=true`). Roles and their `isAdmin` flag are dynamically managed at runtime via `/api/admin/roles`, so custom roles and additional administrative roles can be created.

By convention, Nero's demo corpus uses nine role names:

`INTERN`, `ENGINEERING`, `BACKEND`, `FRONTEND`, `DEVOPS`, `SECURITY`, `PRODUCT`, `SUPPORT`, `ADMIN`.

Role names are normalized to uppercase and must match `^[A-Z][A-Z0-9_]{1,63}$` (enforced by `RoleHierarchyService.validateRoleName`).

## Core Semantics

| Rule | Meaning |
|---|---|
| Edge direction | PARENT → CHILD means PARENT can access documents assigned to CHILD. |
| Transitive | If A → B and B → C, then A can access C's documents (BFS closure). |
| Multiple parents | A role may have multiple parents; access is the union of all reachable descendants. |
| No parent access | A user does NOT automatically gain access to parent-role documents. Access flows parent → child (downstream), not upstream. |
| Active only | Inactive roles are excluded from the hierarchy graph; edges involving inactive roles are ignored. |
| Cycle prevention | Adding an edge that would create a cycle is rejected. |
| Self-loop prevention | PARENT == CHILD is rejected. |
| Admin boundary | A non-admin role cannot inherit from an admin role (`!parent.isAdmin() && child.isAdmin()` is rejected). |
| Admin authority ≠ document visibility | `is_admin=true` grants `/api/admin/**` API access only; document visibility requires explicit DAG edges. |

## Data Model

### `roles` table

| Column | Type | Constraints |
|---|---|---|
| `id` | bigint | PK, identity |
| `name` | varchar(64) | NOT NULL, UNIQUE |
| `display_name` | varchar(100) | NOT NULL |
| `active` | boolean | NOT NULL DEFAULT true |
| `is_admin` | boolean | NOT NULL DEFAULT false |
| `created_at` | timestamp(6) tz | NOT NULL DEFAULT now() |
| `updated_at` | timestamp(6) tz | NOT NULL DEFAULT now() |

### `role_hierarchy` table

| Column | Type | Constraints |
|---|---|---|
| `parent_role_id` | bigint | PK part 1, FK → roles(id) |
| `child_role_id` | bigint | PK part 2, FK → roles(id) |

Constraint `chk_role_hierarchy_no_self_loop`: `parent_role_id <> child_role_id`.

Index `idx_role_hierarchy_child` on `child_role_id`.

### Entities

- `RoleEntity` — maps to `roles`.
- `RoleHierarchyEdge` — maps to `role_hierarchy`, embedded ID `RoleHierarchyEdgeId(parentRoleId, childRoleId)`.
- `RoleHierarchyRepository` — Spring Data JPA repository for edges.
- `RoleRepository` — Spring Data JPA repository for roles.

## Access Computation Algorithm

`RoleHierarchyService.getAccessibleRoleNames(roleName)`:

1. Normalize the role name (trim, uppercase). Null/blank → empty set.
2. Load all active roles from `RoleRepository.findByActiveTrueOrderByIdAsc()`.
3. If the named role is not among active roles → empty set.
4. Load all edges from `RoleHierarchyRepository.findAllByOrderByIdParentRoleIdAscIdChildRoleIdAsc()`.
5. Build an adjacency map `parentId → [childId]` for edges where both endpoints are active.
6. BFS from the start role's ID over the adjacency map, tracking visited IDs to handle DAGs (multiple parents, diamonds) without infinite loops.
7. Collect the names of all visited roles (including the start role).
8. Return an unmodifiable set; cache it in `closureCache` (ConcurrentHashMap) keyed by normalized role name.

`RoleHierarchyService.canAccess(callerRoleName, requiredRoleName)`:
- Returns `getAccessibleRoleNames(callerRoleName).contains(requiredRoleName)`.

### Example

Given edges ADMIN → BACKEND, BACKEND → INTERN:

- `getAccessibleRoleNames("INTERN")` → `{INTERN}`
- `getAccessibleRoleNames("BACKEND")` → `{BACKEND, INTERN}`
- `getAccessibleRoleNames("ADMIN")` → `{ADMIN, BACKEND, INTERN}`

INTERN does **not** access BACKEND or ADMIN documents. BACKEND does **not** access ADMIN documents unless an edge ADMIN → BACKEND exists (direction matters: the parent gets the child's access).

## Edge Management

`RoleHierarchyService.addEdge(parentRoleId, childRoleId)`:

1. Reject null IDs (HTTP 400).
2. Reject self-loops (HTTP 400).
3. Acquire `pg_advisory_xact_lock(918273645)` (serializes concurrent hierarchy changes).
4. Load parent and child roles; reject if not found (HTTP 404).
5. Reject if either role is inactive (HTTP 409).
6. Reject if edge already exists (HTTP 409).
7. Reject if `!parent.isAdmin() && child.isAdmin()` (HTTP 400 "Non-administrator role cannot inherit from an administrator role").
8. Call `isReachable(childRoleId, parentRoleId)` — BFS from child over existing edges; if parent is reachable, adding the edge would create a cycle → HTTP 409.
9. Persist the edge; invalidate `closureCache` after commit.

`removeEdge(parentRoleId, childRoleId)`:
- Reject null IDs (HTTP 400).
- Acquire the advisory lock.
- Reject if edge does not exist (HTTP 404).
- Delete; invalidate cache after commit.

Role deactivation/deletion safety (`ensureRoleSafeToDeactivateOrDelete`):
- Reject deactivating/deleting the last active admin role.
- Reject if users are assigned to the role.
- Reject if documents are assigned to the role (`countByDefaultRoleId`).
- Reject if hierarchy edges reference the role.

## Role Lifecycle

`createRole(CreateRoleRequest)`:
- Validates name pattern and uniqueness.
- Requires non-blank display name.
- Sets `active=true`, `is_admin` from request.
- Invalidates cache after commit.

`updateRole(roleId, UpdateRoleRequest)`:
- Optional display name and active flag changes.
- Deactivating a role runs `ensureRoleSafeToDeactivateOrDelete`.
- Invalidates cache after commit.

`deleteRole(roleId)`:
- Runs `ensureRoleSafeToDeactivateOrDelete`.
- Deletes the role; cascading is not configured on edge FKs, so edges must be removed first (the safety check prevents deletion while edges exist).

## Cache

`closureCache` (`ConcurrentHashMap<String, Set<String>>`):
- Key: normalized role name.
- Value: unmodifiable accessible role name set.
- Invalidated via `TransactionSynchronization.afterCommit()` on write transactions, or immediately when no transaction is active.
- Note: the cache is in-process only; in a multi-instance deployment, each instance maintains its own cache and invalidates on its own commits. Cross-instance cache invalidation is not implemented.

## Administrative Authority

`RoleEntity.isAdmin`:
- Stored as `is_admin` boolean on `roles`.
- Migration V3 sets ADMIN `is_admin=true`; INTERN and BACKEND `is_admin=false`.
- `SecurityConfig` maps `hasRole("ADMIN")` to the `ROLE_ADMIN` authority, added by `JwtAuthFilter` when `role.isAdmin()`.
- Admin endpoints: `/api/admin/**` (users and roles).
- `AdminUserService.updateUserRole` rejects assigning an admin role to a user via user-role update ("Administrator roles cannot be assigned via user role update") and rejects modifying admin accounts.

Administrative authority is separate from document visibility. An admin with no DAG edges sees only ADMIN-tagged documents.

## Related Documents

- [authorization-architecture.md](./authorization-architecture.md) — How authorization uses the hierarchy.
- [document-access-enforcement.md](../06-security/document-access-enforcement.md) — Document access filtering.
- [role-hierarchy-security.md](../06-security/role-hierarchy-security.md) — Security analysis.
- [admin-role-api.md](../03-backend/admin-role-api.md) — Role management endpoints.
- [admin-user-api.md](../03-backend/admin-user-api.md) — User management endpoints.
- [migration-history.md](../05-database/migration-history.md) — V3 migration detail.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdge.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdgeId.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/RoleRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/RoleHierarchyRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AdminRoleController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AdminUserController.java`
- `silo-backend/src/main/resources/db/migration/V3__dynamic_roles_and_hierarchy.sql`

---
*End of document. Classification: SECURITY — role hierarchy design.*