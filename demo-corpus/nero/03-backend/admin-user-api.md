---
title: "Admin User API"
document_id: "NERO-03-007"
access_role: "ADMIN"
tenant_id: "nero"
---

# Admin User API

## Purpose and Audience

This document details the admin user management endpoints: listing, creating, resetting passwords, changing roles, activating/deactivating, and deleting users. All endpoints require `hasRole("ADMIN")`.

**Audience:** Administrators and backend/security engineers managing user accounts.

**Access role:** ADMIN. Account administration.

## Authorization

All endpoints under `/api/admin/users` require `hasRole("ADMIN")`, enforced by `SecurityConfig`. `JwtAuthFilter` grants `ROLE_ADMIN` only when `role.isAdmin()` is true.

## Endpoints

| Endpoint | Method | Controller | Service |
|---|---|---|---|
| `/api/admin/users` | GET | `AdminUserController` | `AdminUserService.listAllUsers` |
| `/api/admin/users/{id}` | GET | `AdminUserController` | `AdminUserService.getUser` |
| `/api/admin/users` | POST | `AdminUserController` | `AdminUserService.createUser` |
| `/api/admin/users/{id}/reset-password` | POST | `AdminUserController` | `AdminUserService.resetPassword` |
| `/api/admin/users/{id}/role` | PATCH | `AdminUserController` | `AdminUserService.updateUserRole` |
| `/api/admin/users/{id}/status` | PATCH | `AdminUserController` | `AdminUserService.updateUserStatus` |
| `/api/admin/users/{id}` | DELETE | `AdminUserController` | `AdminUserService.deleteUser` |

## GET /api/admin/users

Response: list of `AdminUserResponse(id, name, email, role, isAdmin, active, mustChangePassword, tempPasswordExpiresAt, createdAt, updatedAt)`. Ordered by ID ascending.

## GET /api/admin/users/{userId}

Response: `AdminUserResponse` for the user. HTTP 404 "User not found" if absent.

## POST /api/admin/users

### Request (`CreateUserRequest`)

| Field | Type | Constraints | Description |
|---|---|---|---|
| `name` | String | `@NotBlank`, `@Size(max=100)` | User display name |
| `email` | String | `@NotBlank`, `@Email` | User email |
| `role` | String | `@NotBlank` | Role name (must be active) |

### Response (`AdminUserCredentialResponse`)

| Field | Type | Description |
|---|---|---|
| `user` | `AdminUserResponse` | Created user (no password) |
| `temporaryPassword` | String | One-time temporary password (shown once) |

### Behavior (`AdminUserService.createUser`)

1. Normalize email (trim, lowercase); HTTP 409 "Email already registered" if exists.
2. `roleHierarchyService.requireActiveRole(request.role)` — HTTP 400 "Unknown role" or HTTP 409 "Role is inactive".
3. Generate a 16-character temporary password (`TemporaryPasswordGenerator`).
4. Create `User` with `active=true`, `mustChangePassword=true`, `tempPasswordExpiresAt = now + 48h`, `tokenVersion=0`, BCrypt password hash of the temp password.
5. `saveAndFlush`; return the user and the temporary password.

The temporary password is returned exactly once and is not recoverable afterward.

## POST /api/admin/users/{userId}/reset-password

### Response (`AdminUserCredentialResponse`)

`user` + new `temporaryPassword`.

### Behavior (`AdminUserService.resetPassword`)

1. Load target user for update (`findByIdForUpdate`); HTTP 404 if not found.
2. HTTP 400 "Admins cannot reset their own password" if the caller is the target.
3. Generate a new temporary password; set BCrypt hash, `mustChangePassword=true`, `tempPasswordExpiresAt = now + 48h`, `tokenVersion + 1`.
4. `saveAndFlush`; return user and temporary password.

The token version increment invalidates the target's existing sessions.

## PATCH /api/admin/users/{userId}/role

### Request (`UpdateUserRoleRequest`)

| Field | Type | Constraints | Description |
|---|---|---|---|
| `role` | String | `@NotBlank` | Target role name |

### Response

`AdminUserResponse`.

### Behavior (`AdminUserService.updateUserRole`)

1. `requireActiveRole(targetRoleName)`.
2. HTTP 400 "Administrator roles cannot be assigned via user role update" if `targetRole.isAdmin()`.
3. Load target user; HTTP 404 if not found.
4. HTTP 400 "Admins cannot modify their own role" if caller is target.
5. HTTP 403 "Administrator accounts cannot be modified" if `target.getRole().isAdmin()`.
6. Set role, `tokenVersion + 1`; save.

## PATCH /api/admin/users/{userId}/status

### Request (`UpdateUserStatusRequest`)

| Field | Type | Constraints | Description |
|---|---|---|---|
| `active` | Boolean | `@NotNull` | Desired active state |

### Response

`AdminUserResponse`.

### Behavior (`AdminUserService.updateUserStatus`)

1. If `active=false`, acquire `pg_advisory_xact_lock(918273646)` (serializes deactivations).
2. Load target user; HTTP 404 if not found.
3. HTTP 400 "Admins cannot deactivate their own account" if deactivating self.
4. If state unchanged, return current.
5. If deactivating:
   - HTTP 409 "Cannot deactivate the last active administrator" if the target is an admin and `countByRoleIsAdminTrueAndActiveTrue() <= 1`.
   - Set `active=false`, `tokenVersion + 1`.
6. If activating: set `active=true`.
7. Save.

## DELETE /api/admin/users/{userId}

### Response

HTTP 204 No Content.

### Behavior (`AdminUserService.deleteUser`)

1. Acquire `pg_advisory_xact_lock(918273646)`.
2. Load target; HTTP 404 if not found.
3. HTTP 400 "Admins cannot delete their own account" if self.
4. HTTP 409 "Cannot delete the last active administrator" if target is an active admin and `<= 1` active admins remain.
5. `documentRepository.clearUploadedBy(userId)` — sets `documents.uploaded_by = NULL`.
6. `conversationRepository.clearUser(userId)` — sets `conversations.user_id = NULL`.
7. `userRepository.delete(target)`; flush.

## Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 403 | (servlet) | Caller is not ADMIN |
| 404 | User not found | User ID does not exist |
| 409 | Email already registered | Create with existing email |
| 400 | Unknown role: X | Role not in database |
| 409 | Role is inactive: X | Role inactive |
| 400 | Admins cannot reset their own password | Self-reset |
| 400 | Admins cannot modify their own role | Self role change |
| 403 | Administrator accounts cannot be modified | Target is an admin |
| 400 | Admins cannot deactivate their own account | Self-deactivation |
| 409 | Cannot deactivate the last active administrator | Last admin |
| 409 | Cannot delete the last active administrator | Last admin |
| 400 | Admins cannot delete their own account | Self-deletion |

## Frontend Integration

`silo-frontend/src/components/AdminUsersPanel.jsx`:
- `fetchAdminUsers()`, `createAdminUser()`, `getAdminUser()`, `resetAdminUserPassword()`, `updateAdminUserRole()`, `updateAdminUserStatus()`, `deleteAdminUser()`.
- Temporary password shown in a credential modal; "Copied" via clipboard API; not shown again after dismiss.

## Related Documents

- [admin-role-api.md](./admin-role-api.md) — Role management endpoints.
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md) — Temporary passwords and account lifecycle.
- [authentication-and-jwt.md](../06-security/authentication-and-jwt.md) — JWT and token versioning.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG.
- [api-reference.md](./api-reference.md) — Consolidated endpoint list.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AdminUserController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/TemporaryPasswordGenerator.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/PasswordPolicy.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/AdminUserResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/AdminUserCredentialResponse.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/CreateUserRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/UpdateUserRoleRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/UpdateUserStatusRequest.java`
- `silo-frontend/src/components/AdminUsersPanel.jsx`
- `silo-frontend/src/api/client.js`

---
*End of document. Classification: ADMIN — account administration.*