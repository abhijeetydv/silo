---
title: "Authentication Architecture"
document_id: "NERO-02-007"
access_role: "SECURITY"
tenant_id: "nero"
---

# Authentication Architecture

## Purpose and Audience

This document describes how Silo authenticates users: the JWT lifecycle, validation, restricted temporary-password sessions, and the per-request filter that populates the security context.

**Audience:** Security engineers and backend engineers working on authentication.

**Access role:** SECURITY. Authentication internals.

## Authentication vs Authorization (Quick Distinction)

- **Authentication** (this document): proving who the user is — validating credentials, issuing and verifying JWTs, confirming the account is active.
- **Authorization** (see [authorization-architecture.md](./authorization-architecture.md)): deciding what the authenticated user may access — role-based endpoint rules and document-level access.

## Component Diagram

```mermaid
flowchart TD
    subgraph Client [Client]
        UI[Browser / React frontend]
    end

    subgraph Filter [Servlet filter]
        JAF[JwtAuthFilter<br/>OncePerRequestFilter]
    end

    subgraph Context [Security context]
        SC[SecurityContextHolder<br/>UsernamePasswordAuthenticationToken]
    end

    subgraph Service [Auth service]
        AS[AuthService]
        JSV[JwtService]
    end

    subgraph Repo [Repository]
        UR[UserRepository]
    end

    UI -->|POST /api/auth/login<br/>{email, password}| AS
    AS --> UR: findByEmail
    AS -->|passwordEncoder.matches| AS
    AS -->|checks active, role active,<br/>temp password not expired| AS
    AS --> JSV: generateToken(email, role,<br/>tokenVersion, mustChangePassword)
    JSV-->>AS: HS256 JWT
    AS-->>UI: AuthResponse {token, name, email, role, mustChangePassword}

    UI -->|Authorization: Bearer <token>| JAF
    JAF --> JSV: parseToken(token)
    JSV-->>JAF: JwtPrincipal(email, role,<br/>tokenVersion, restricted)
    JAF --> UR: findByEmail(email)
    UR-->>JAF: User (+ RoleEntity)
    JAF -->|validate active, role active,<br/>tokenVersion match, role match,<br/>restricted == mustChangePassword| SC
    SC -->|authorities ROLE_ADMIN / ROLE_<role>| Controllers[REST controllers]
```

## JWT Details

`JwtService` issues and verifies stateless HS256 JWTs.

### Claims

| Claim | Key | Type | Meaning |
|---|---|---|---|
| Subject | `sub` | String | User email |
| Role | `role` | String | Role name, uppercased and trimmed |
| Token version | `tokenVersion` | Number | Integer matching `User.tokenVersion` |
| Restricted | `restricted` | Boolean | `true` when `mustChangePassword=true` |

### Issuance

`JwtService.generateToken(email, role, tokenVersion, restricted)`:
- Requires a non-blank role.
- Sets issued-at and expiration (now + `app.jwt.expiration-ms`, default 86400000 ms = 24 hours).
- Signs with HMAC-SHA256 using `app.jwt.secret`.

Convenience overloads:
- `generateToken(email, role)` → version 0, not restricted.
- `generateToken(email, role, tokenVersion)` → not restricted.

### Parsing

`JwtService.parseToken(token)` returns `Optional<JwtPrincipal>`:
- Verifies signature; any `JwtException` or `IllegalArgumentException` → `Optional.empty()`.
- Requires non-blank email and role, token version ≥ 0.
- Returns `JwtPrincipal(email, role, tokenVersion, restricted)`.

`JwtPrincipal` is a record: `(String email, String role, int tokenVersion, boolean restricted)`.

## Login Flow

`AuthController.login` → `AuthService.login(LoginRequest)`:

1. Normalize email: trim, lowercase.
2. `userRepository.findByEmail(normalizedEmail)` → HTTP 401 "Invalid credentials" if absent.
3. `passwordEncoder.matches(request.password, user.getPassword)` (BCrypt) → HTTP 401 "Invalid credentials" if mismatch.
4. `user.isActive()` → HTTP 403 "User account is deactivated" if false.
5. `role != null && role.isActive()` → HTTP 403 "Assigned role is inactive" if false.
6. If `mustChangePassword=true` and (`tempPasswordExpiresAt == null` or not after now) → HTTP 403 "Temporary password has expired. Please contact an administrator."
7. `jwtService.generateToken(email, roleName, user.getTokenVersion(), user.isMustChangePassword())`.
8. Return `AuthResponse(token, name, email, roleName, mustChangePassword)`.

## Restricted (Temporary-Password) Sessions

When a user must change their password (`mustChangePassword=true` with a valid temporary password):
- The login JWT has `restricted=true`.
- `JwtAuthFilter` creates a principal with `restricted=true` and grants only `ROLE_PASSWORD_CHANGE_REQUIRED`.
- Any request except `POST /api/auth/change-password` receives HTTP 403 `{"error":"Password change required"}`.
- The change-password endpoint is allowed for the restricted principal.

This ensures a temporary-password holder cannot read documents or chat until they set a new password.

## Per-Request Validation (`JwtAuthFilter`)

`JwtAuthFilter` extends `OncePerRequestFilter` and runs before `UsernamePasswordAuthenticationFilter`:

1. Read `Authorization` header; if missing or not `Bearer `, pass through unauthenticated.
2. `jwtService.parseToken(token)` → if empty, pass through unauthenticated.
3. `userRepository.findByEmail(principal.email())` → if absent, pass through unauthenticated.
4. Validate all of:
   - `user.isActive()`
   - `role != null && role.isActive()`
   - `user.getTokenVersion() == principal.tokenVersion()`
   - `role.getName().equals(principal.role())`
   - `user.isMustChangePassword() == principal.restricted()`
5. On any failure or `RuntimeException`, leave the security context unauthenticated (fail closed).
6. If `mustChangePassword`:
   - If not a change-password request → HTTP 403 `{"error":"Password change required"}`.
   - Else set authentication with `ROLE_PASSWORD_CHANGE_REQUIRED`.
7. Else:
   - If `role.isAdmin()` → add `ROLE_ADMIN`.
   - If role name is not `"ADMIN"` → add `ROLE_<role name>`.
   - Set authentication with `JwtPrincipal` (not restricted).

`shouldNotFilterAsyncDispatch()` returns `false`, so the filter also applies to async dispatches (relevant for SSE streaming).

## Token Versioning

`User.tokenVersion` is incremented in these scenarios:
- Password change via `AuthService.changePassword` (+1).
- Password reset via `AdminUserService.resetPassword` (+1).
- Role update via `AdminUserService.updateUserRole` (+1).
- User deactivation via `AdminUserService.updateUserStatus` (active → false) (+1).

Because `JwtAuthFilter` compares the stored `tokenVersion` with the JWT's claim on every request, incrementing it invalidates all previously issued JWTs for that user. This is the session invalidation mechanism.

## Password Encoding

`SecurityConfig.passwordEncoder()` returns `BCryptPasswordEncoder`. Passwords are stored as BCrypt hashes in `users.password`. Plaintext passwords are never logged or returned.

## Temporary Passwords

Generated by `TemporaryPasswordGenerator`:
- 16 characters.
- At least one character from each class: uppercase (excluding ambiguous `0Oo1lI|`), lowercase, digits (`23456789`), special (`!@#$%^&*-_=+`).
- Fisher-Yates shuffled with `SecureRandom`.
- Validated against `PasswordPolicy`.

Set on user creation and reset:
- `password` = BCrypt(temp password).
- `mustChangePassword = true`.
- `tempPasswordExpiresAt = now + 48 hours`.
- `tokenVersion = 0`.

## Session Lifecycle

| Event | Token state |
|---|---|
| Login | JWT issued with current `tokenVersion` and `restricted = mustChangePassword` |
| Password change | `tokenVersion + 1`; new unrestricted JWT issued; old JWTs invalidated |
| Password reset (admin) | `tokenVersion + 1`; new temporary password; old JWTs invalidated |
| Role change (admin) | `tokenVersion + 1`; old JWTs invalidated |
| Deactivation | `tokenVersion + 1`; user can no longer log in; old JWTs invalidated |
| Expiration (`JWT_EXPIRATION_MS`) | JWT expires naturally (default 24h) |

There is no explicit token blacklist or revocation endpoint. Revocation is implicit through `tokenVersion` mismatch and expiration.

## Related Documents

- [authorization-architecture.md](./authorization-architecture.md) — Authorization model.
- [role-hierarchy-design.md](./role-hierarchy-design.md) — Role DAG.
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md) — Temporary passwords and account activation.
- [authentication-api.md](../03-backend/authentication-api.md) — Auth endpoint reference.
- [authentication-and-jwt.md](../06-security/authentication-and-jwt.md) — JWT security details.
- [authentication-troubleshooting.md](../10-operations/authentication-troubleshooting.md) — Troubleshooting.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/SecurityConfig.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/PasswordPolicy.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/TemporaryPasswordGenerator.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/controller/AuthController.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/User.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/resources/application.properties` (app.jwt.*)

---
*End of document. Classification: SECURITY — authentication internals.*