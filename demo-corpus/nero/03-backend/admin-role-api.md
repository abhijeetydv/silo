---
title: "Admin Role API"
document_id: "NERO-03-008"
access_role: "ADMIN"
tenant_id: "nero"
---

# Admin Role API

## Purpose and Audience

This document details the admin role and hierarchy management endpoints: listing roles, creating/updating/deleting roles, and managing role hierarchy edges. All endpoints require `hasRole("ADMIN")`.

**Audience:** Administrators and security engineers managing roles and access rules.

**Access role:** ADMIN. Role and access-rule administration.

## Authorization

All endpoints under `/api/admin/roles` require `hasRole("ADMIN")`, enforced by `SecurityConfig`.

## Endpoints

| Endpoint | Method | Controller | Service |
|---|---|---|---|
| `/api/admin/roles` | GET | `AdminRoleController` | `RoleHierarchyService.listRoles` |
| `/api/admin/roles` | POST | `AdminRoleController` | `RoleHierarchyService.createRole` |
| `/api/admin/roles/{id}` | PATCH | `AdminRoleController` | `RoleHierarchyService.updateRole` |
| `/api/admin/roles/{id}` | DELETE | `AdminRoleController` | `RoleHierarchyService.deleteRole` |
| `/api/admin/roles/edges` | GET | `AdminRoleController` | `RoleHierarchyService.listEdges` |
| `/api/admin/roles/edges` | POST | `AdminRoleController` | `RoleHierarchyService.addEdge` |
| `/api/admin/roles/edges` | DELETE | `AdminRoleController` | `RoleHierarchyService.removeEdge` |

## GET /api/admin/roles

Response: list of `RoleResponse(id, name, displayName, active, isAdmin, createdAt, updatedAt)`, ordered by ID ascending.

## POST /api/admin/roles

### Request (`CreateRoleRequest`)

| Field | Type | Constraints | Description |
|---|---|---|---|
| `name` | String | `@NotBlank`, `@Size(max=64)` | Role name |
| `displayName` | String | `@NotBlank`, `@Size(max=100)` | Display name |
| `isAdmin` | boolean | — | Administrative authority flag |

### Response

`RoleResponse`.

### Behavior (`RoleHierarchyService.createRole`)

1. `validateRoleName(name)`: normalized to uppercase, must match `^[A-Z][A-Z0-9_]{1,63}$`; HTTP 400 otherwise.
2. `displayName` must be non-blank; HTTP 400 otherwise.
3. `roleRepository.existsByNameIgnoreCase(normalizedName)` → HTTP 409 "Role already exists".
4. Save `RoleEntity(name, displayName, active=true, isAdmin)`.
5. Invalidate `closureCache` after commit.

## PATCH /api/admin/roles/{roleId}

### Request (`UpdateRoleRequest`)

| Field | Type | Constraints | Description |
|---|---|---|---|
| `displayName` | String | `@Size(max=100)` | New display name |
| `active` | Boolean | — | New active state |

### Response

`RoleResponse`.

### Behavior (`RoleHierarchyService.updateRole`)

1. Load role by ID; HTTP 404 if not found.
2. If `displayName` provided: must be non-blank after trim; HTTP 400 otherwise.
3. If `active` changes to `false`: `ensureRoleSafeToDeactivateOrDelete(role, "deactivate")`.
4. Save; invalidate cache after commit.

## DELETE /api/admin/roles/{roleId}

### Response

HTTP 204 No Content.

### Behavior (`RoleHierarchyService.deleteRole`)

1. Load role; HTTP 404 if not found.
2. `ensureRoleSafeToDeactivateOrDelete(role, "delete")`.
3. Delete role; invalidate cache after commit.

## `ensureRoleSafeToDeactivateOrDelete`

Rejects (HTTP 409) if any of:
- The role is an admin and `countByIsAdminTrueAndActiveTrue() <= 1` ("Cannot <action> the last active administrator role").
- `userRepository.countByRoleId(roleId) > 0` ("...while users are assigned to it").
- `documentRepository.countByDefaultRoleId(roleId) > 0` ("...while documents are assigned to it").
- `roleHierarchyRepository.countByIdParentRoleIdOrIdChildRoleId(roleId, roleId) > 0` ("...while hierarchy edges reference it").

## GET /api/admin/roles/edges

Response: list of `RoleEdgeResponse(parentRoleId, parentRoleName, childRoleId, childRoleName)`, ordered by parent then child.

## POST /api/admin/roles/edges

### Request (`RoleEdgeRequest`)

| Field | Type | Constraints | Description |
|---|---|---|---|
| `parentRoleId` | Long | `@NotNull` | Parent role ID |
| `childRoleId` | Long | `@NotNull` | Child role ID |

### Response

`RoleEdgeResponse`.

### Behavior (`RoleHierarchyService.addEdge`)

1. Null IDs → HTTP 400.
2. Self-loop (`parentRoleId == childRoleId`) → HTTP 400.
3. Acquire `pg_advisory_xact_lock(918273645)`.
4. Load parent and child roles; HTTP 404 if not found.
5. Either inactive → HTTP 409 "Hierarchy edges cannot involve inactive roles".
6. Edge already exists → HTTP 409.
7. `!parent.isAdmin() && child.isAdmin()` → HTTP 400 "Non-administrator role cannot inherit from an administrator role".
8. `isReachable(childRoleId, parentRoleId)` (cycle check) → HTTP 409 "Adding edge would create a cycle".
9. Save edge; invalidate cache after commit.

## DELETE /api/admin/roles/edges

Query parameters: `parentRoleId`, `childRoleId`.

### Response

HTTP 204 No Content.

### Behavior (`RoleHierarchyService.removeEdge`)

1. Null IDs → HTTP 400.
2. Acquire advisory lock.
3. Edge must exist; HTTP 404 "Role hierarchy edge not found" otherwise.
4. Delete; invalidate cache after commit.

## Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 403 | (servlet) | Caller is not ADMIN |
| 404 | Role not found | Role ID does not exist |
| 404 | Parent/child role not found | Edge endpoint role missing |
| 409 | Role already exists: X | Duplicate name on create |
| 400 | Role name must start with a letter... | Name pattern violation |
| 400 | Display name is required | Blank display name |
| 409 | Cannot deactivate/delete the last active administrator role | Last admin role |
| 409 | Cannot <action> role while users are assigned to it | Users depend on role |
| 409 | Cannot <action> role while documents are assigned to it | Documents depend on role |
| 409 | Cannot <action> role while hierarchy edges reference it | Edges depend on role |
| 400 | Self-referencing role edges are not allowed | parent == child |
| 409 | Hierarchy edges cannot involve inactive roles | Inactive endpoint |
| 409 | Role hierarchy edge already exists | Duplicate edge |
| 400 | Non-administrator role cannot inherit from an administrator role | Authority violation |
| 409 | Adding edge would create a cycle in the role hierarchy | Cycle |
| 404 | Role hierarchy edge not found | Edge to delete missing |

## Frontend Integration

`silo-frontend/src/components/AdminRolesPanel.jsx`:
- `fetchAdminRoles()`, `fetchRoleHierarchyEdges()`, `createAdminRole()`, `updateAdminRole()`, `deleteAdminRole()`, `addRoleHierarchyEdge()`, `removeRoleHierarchyEdge()`.
- Renders role table, DAG edge list, and per-role access overview (own docs, direct access, inherited access, accessible by).
- Disables standard→admin edges and validates cycles client-side before submission; server re-validates.

## Related Documents

- [admin-user-api.md](./admin-user-api.md) — User management endpoints.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG design.
- [authorization-architecture.md](../02-architecture/authorization-architecture.md) — Authorization model.
- [role-hierarchy-security.md](../06-security/role-hierarchy-security.md) — Role hierarchy security.
- [api-reference.md](./api-reference.md) — Consolidated endpoint list.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AdminRoleController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/RoleRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/repository/RoleHierarchyRepository.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdge.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleHierarchyEdgeId.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/RoleResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/CreateRoleRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/UpdateRoleRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/RoleEdgeRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/RoleEdgeResponse.java`
- `silo-frontend/src/components/AdminRolesPanel.jsx`
- `silo-frontend/src/api/client.js`

---
*End of document. Classification: ADMIN — role administration.*