---
title: "Authentication API"
document_id: "NERO-03-003"
access_role: "SECURITY"
tenant_id: "nero"
---

# Authentication API

## Purpose and Audience

This document details the authentication endpoints: login and change-password. It covers request/response structures, authorization requirements, validation, and failure scenarios.

**Audience:** Security engineers and backend engineers implementing or debugging authentication.

**Access role:** SECURITY. Authentication internals.

## Endpoints

| Endpoint | Method | Auth required | Controller |
|---|---|---|---|
| `/api/auth/login` | POST | None (permitAll) | `AuthController` |
| `/api/auth/change-password` | POST | Authenticated (incl. restricted) | `AuthController` |

## POST /api/auth/login

### Request

`LoginRequest` record:

| Field | Type | Constraints | Description |
|---|---|---|---|
| `email` | String | `@NotBlank`, `@Email` | User email |
| `password` | String | `@NotBlank` | User password |

### Response

`AuthResponse` record:

| Field | Type | Description |
|---|---|---|
| `token` | String | HS256 JWT |
| `name` | String | User display name |
| `email` | String | User email |
| `role` | String | Role name |
| `mustChangePassword` | boolean | Whether a password change is required |

### Behavior (`AuthService.login`)

1. Email is normalized (trimmed, lowercased).
2. User is loaded by email; HTTP 401 "Invalid credentials" if absent.
3. Password is verified with `BCryptPasswordEncoder`; HTTP 401 "Invalid credentials" if mismatch.
4. `user.isActive()` must be true; HTTP 403 "User account is deactivated" otherwise.
5. `role != null && role.isActive()`; HTTP 403 "Assigned role is inactive" otherwise.
6. If `mustChangePassword=true` and `tempPasswordExpiresAt` is null or not in the future → HTTP 403 "Temporary password has expired. Please contact an administrator."
7. JWT issued via `JwtService.generateToken(email, roleName, tokenVersion, mustChangePassword)`.

### JWT Claims

| Claim | Value |
|---|---|
| `sub` | email |
| `role` | role name (uppercase) |
| `tokenVersion` | current `user.tokenVersion` |
| `restricted` | `user.isMustChangePassword()` |

### Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 401 | Invalid credentials | Unknown email or wrong password |
| 403 | User account is deactivated | `active = false` |
| 403 | Assigned role is inactive | Role inactive |
| 403 | Temporary password has expired... | `tempPasswordExpiresAt` in the past |

## POST /api/auth/change-password

### Request

`ChangePasswordRequest` record:

| Field | Type | Constraints | Description |
|---|---|---|---|
| `currentPassword` | String | `@NotBlank` | Current password |
| `newPassword` | String | `@NotBlank`, `@Size(min=8, max=100)` | New password |

### Response

`AuthResponse` (same shape as login, with `mustChangePassword=false`).

### Behavior (`AuthService.changePassword`)

1. Requires authenticated principal (`JwtPrincipal.email()` non-null); HTTP 401 otherwise.
2. Loads user by email for update (`findByEmailForUpdate`, pessimistic write lock); HTTP 401 if not found.
3. `user.isActive()`; HTTP 403 if false.
4. Role active check; HTTP 403 if inactive.
5. Temporary-password expiry check; HTTP 403 if expired.
6. `passwordEncoder.matches(currentPassword, user.getPassword)`; HTTP 401 "Current password is incorrect" if mismatch.
7. `PasswordPolicy.validate(newPassword)` — 8–100 chars, upper/lower/digit/special, no whitespace; HTTP 400 on failure.
8. New password must differ from current; HTTP 400 "New password must differ from current password".
9. Sets `password` (BCrypt), `mustChangePassword=false`, `tempPasswordExpiresAt=null`, `tokenVersion = tokenVersion + 1`.
10. `saveAndFlush`; issues a new unrestricted JWT.

### Restricted Sessions

A user with `mustChangePassword=true` receives a `restricted=true` JWT at login. `JwtAuthFilter` permits only `POST /api/auth/change-password` for restricted principals; all other requests get HTTP 403 `{"error":"Password change required"}`.

### Failure Scenarios

| HTTP status | Message | Cause |
|---|---|---|
| 401 | Authentication required | No principal |
| 401 | User not found | Email not in database |
| 403 | User account is deactivated | `active = false` |
| 403 | Assigned role is inactive | Role inactive |
| 403 | Temporary password has expired... | Expired temp password |
| 401 | Current password is incorrect | BCrypt mismatch |
| 400 | Password must be between 8 and 100 characters | Length violation |
| 400 | Password must not contain whitespace | Whitespace present |
| 400 | Password must contain at least one uppercase letter | Missing upper |
| 400 | Password must contain at least one lowercase letter | Missing lower |
| 400 | Password must contain at least one digit | Missing digit |
| 400 | Password must contain at least one special character | Missing special |
| 400 | New password must differ from current password | Same password |

## Token Versioning and Session Invalidation

`tokenVersion` is incremented on:
- Password change (`AuthService.changePassword`).
- Password reset (`AdminUserService.resetPassword`).
- Role update (`AdminUserService.updateUserRole`).
- Deactivation (`AdminUserService.updateUserStatus`).

`JwtAuthFilter` compares `user.getTokenVersion()` with the JWT's `tokenVersion` claim on every request. Mismatch → the request is treated as unauthenticated (fail closed). This is Silo's session invalidation mechanism; there is no explicit token blacklist.

## Frontend Integration

`silo-frontend/src/api/client.js`:
- `api.post("/api/auth/login", { email, password })` → stores the `AuthResponse` in localStorage under `silo_auth`.
- `changePassword(currentPassword, newPassword)` → `POST /api/auth/change-password`.
- The axios request interceptor attaches `Authorization: Bearer <token>` from stored auth.
- On 401 (except login), `triggerUnauthorized()` clears stored auth and navigates to login.

## Related Documents

- [authentication-architecture.md](../02-architecture/authentication-architecture.md) — Authentication design.
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md) — Temporary passwords and account lifecycle.
- [api-reference.md](./api-reference.md) — Consolidated endpoint list.
- [validation-rules.md](./validation-rules.md) — Password policy details.
- [authentication-and-jwt.md](../06-security/authentication-and-jwt.md) — JWT security details.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AuthController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/PasswordPolicy.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/LoginRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/ChangePasswordRequest.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/dto/AuthResponse.java`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/components/AuthForm.jsx`
- `silo-frontend/src/components/ChangePasswordForm.jsx`

---
*End of document. Classification: SECURITY — authentication API.*