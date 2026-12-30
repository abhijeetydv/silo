---
title: "Backend Validation Rules"
document_id: "NERO-03-010"
access_role: "BACKEND"
tenant_id: "nero"
---

# Backend Validation Rules

## Purpose and Audience

This document consolidates all server-side validation rules in Silo: DTO bean validation, service-level business rules, password policy, role naming, and frontmatter validation.

**Audience:** Backend engineers implementing or debugging validation.

**Access role:** BACKEND. Validation implementation.

## Validation Layers

| Layer | Mechanism | Examples |
|---|---|---|
| DTO bean validation | Jakarta Bean Validation (`@NotBlank`, `@Email`, `@Size`) on controller `@RequestBody` | `LoginRequest`, `ChatRequest`, `CreateUserRequest`, `CreateRoleRequest` |
| Service business rules | Explicit `ResponseStatusException` throws in services | Password policy, role name pattern, cycle detection |
| Frontmatter validation | `MarkdownFrontmatterParser` validation of YAML fields | `access_role` must be active role, no `allowed_roles` |
| Security validation | `JwtAuthFilter` per-request principal validation | tokenVersion match, role match, active flags |

## DTO Validation Rules

### `LoginRequest`

| Field | Rule |
|---|---|
| `email` | `@NotBlank`, `@Email` |
| `password` | `@NotBlank` |

### `ChangePasswordRequest`

| Field | Rule |
|---|---|
| `currentPassword` | `@NotBlank` |
| `newPassword` | `@NotBlank`, `@Size(min=8, max=100)` |

### `ChatRequest`

| Field | Rule |
|---|---|
| `question` | `@NotBlank` |
| `history` | `@Size(max=6)`; each element `@Valid ChatMessage` |
| `conversationId` | UUID (optional) |

### `ChatMessage`

| Field | Rule |
|---|---|
| `role` | `@NotBlank` |
| `content` | `@NotBlank` |

### `CreateUserRequest`

| Field | Rule |
|---|---|
| `name` | `@NotBlank`, `@Size(max=100)` |
| `email` | `@NotBlank`, `@Email` |
| `role` | `@NotBlank` |

### `CreateRoleRequest`

| Field | Rule |
|---|---|
| `name` | `@NotBlank`, `@Size(max=64)` |
| `displayName` | `@NotBlank`, `@Size(max=100)` |
| `isAdmin` | boolean (no constraint) |

### `UpdateRoleRequest`

| Field | Rule |
|---|---|
| `displayName` | `@Size(max=100)` |
| `active` | Boolean (optional) |

### `RoleEdgeRequest`

| Field | Rule |
|---|---|
| `parentRoleId` | `@NotNull` |
| `childRoleId` | `@NotNull` |

### `UpdateUserRoleRequest`

| Field | Rule |
|---|---|
| `role` | `@NotBlank` |

### `UpdateUserStatusRequest`

| Field | Rule |
|---|---|
| `active` | `@NotNull` |

## Password Policy (`PasswordPolicy.validate`)

Applied in `AuthService.changePassword` and satisfied by `TemporaryPasswordGenerator.generate`.

| Rule | Requirement |
|---|---|
| Length | 8–100 characters |
| Uppercase | At least one `A–Z` |
| Lowercase | At least one `a–z` |
| Digit | At least one `0–9` |
| Special | At least one non-letter, non-digit, non-whitespace character |
| Whitespace | Not allowed |
| Null | Rejected |

Example valid: `ValidPass#1`.

## Role Name Validation (`RoleHierarchyService.validateRoleName`)

- Normalized to uppercase and trimmed.
- Pattern: `^[A-Z][A-Z0-9_]{1,63}$` — must start with a letter, contain only uppercase letters, digits, and underscores, total length 2–64 characters.
- HTTP 400: "Role name must start with a letter and contain only A-Z, 0-9, or _ (2-64 chars)".

## Frontmatter Validation (`MarkdownFrontmatterParser`)

| Field | Rule |
|---|---|
| `access_role` | Optional string; if present, must name an active role (`requireActiveRole`) |
| `allowed_roles` | Explicitly rejected (HTTP 400) |
| `document_id` | Optional string; blank → absent |
| `title` | Optional string; blank → absent |
| `tenant_id` | Optional string; blank → absent |
| Any field | Non-string value → HTTP 400 "YAML field must be a string" |
| YAML block | Must be a non-empty map; empty → HTTP 400; malformed → HTTP 400; unclosed → HTTP 400 |

## Service-Level Business Validation

### `DocumentService.upload`

| Rule | HTTP status |
|---|---|
| File non-empty | 400 |
| File ends in `.md` | 400 |
| Valid filename (no traversal, not `.`/`..`) | 400 |
| No duplicate `content_hash` | 409 |
| Frontmatter parseable | 400 |
| `access_role` active if present | 400/409 |
| `defaultRole` present when no frontmatter role | 400 |
| At least one indexable chunk | 400 |

### `AuthService.login`

| Rule | HTTP status |
|---|---|
| User exists | 401 |
| Password matches | 401 |
| Account active | 403 |
| Role active | 403 |
| Temp password not expired | 403 |

### `RoleHierarchyService.addEdge`

| Rule | HTTP status |
|---|---|
| Non-null IDs | 400 |
| No self-loop | 400 |
| Both roles active | 409 |
| No duplicate edge | 409 |
| Non-admin cannot inherit from admin | 400 |
| No cycle | 409 |

### `AdminUserService`

| Rule | HTTP status |
|---|---|
| Unique email on create | 409 |
| Target exists | 404 |
| No self reset-password / role change / deactivation / deletion | 400 |
| No modifying admin accounts | 403 |
| No deactivating/deleting last active admin | 409 |

## Client-Side Mirror

`silo-frontend/src/components/ChangePasswordForm.jsx` mirrors `PasswordPolicy` in a client-side checklist (8–100 chars, upper, lower, digit, special, no whitespace). This is UX only; the server re-validates.

## Related Documents

- [error-handling.md](./error-handling.md) — Error handling and status mapping.
- [authentication-api.md](./authentication-api.md) — Auth validation failures.
- [admin-user-api.md](./admin-user-api.md) — User validation failures.
- [admin-role-api.md](./admin-role-api.md) — Role validation failures.
- [document-api.md](./document-api.md) — Document validation failures.
- [chat-api.md](./chat-api.md) — Chat validation failures.
- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md) — Frontmatter validation.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/PasswordPolicy.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/TemporaryPasswordGenerator.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownFrontmatterParser.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/` (all DTO records with validation annotations)
- `silo-frontend/src/components/ChangePasswordForm.jsx` (client-side mirror)

---
*End of document. Classification: BACKEND — validation rules.*