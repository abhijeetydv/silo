---
title: "Authentication and JWT"
document_id: "NERO-06-002"
access_role: "SECURITY"
tenant_id: "nero"
---

# Authentication and JWT

## Purpose and Audience

This document details the JWT lifecycle: issuance, validation, token versioning, restricted sessions, and account state checks.

**Audience:** Security engineers.

**Access role:** SECURITY. Authentication internals.

## JWT Structure

`JwtService` issues stateless HS256 JWTs with these claims:

| Claim | Key | Type | Meaning |
|---|---|---|---|
| Subject | `sub` | String | User email |
| Role | `role` | String | Role name (uppercase, trimmed) |
| Token version | `tokenVersion` | Number | Matches `User.tokenVersion` |
| Restricted | `restricted` | Boolean | `true` when `mustChangePassword=true` |

## Issuance

`JwtService.generateToken(email, role, tokenVersion, restricted)`:
- Requires a non-blank role.
- Sets `iat` and `exp` (now + `app.jwt.expiration-ms`, default 86400000 ms = 24 hours).
- Signs with HMAC-SHA256 using `app.jwt.secret`.

Issued at login (`AuthService.login`) and password change (`AuthService.changePassword`).

## Validation and Parsing

`JwtService.parseToken(token)` returns `Optional<JwtPrincipal>`:
- Verifies the HS256 signature; any exception → empty.
- Requires non-blank email and role, token version ≥ 0.
- `JwtPrincipal(email, role, tokenVersion, restricted)`.

## Per-Request Validation (`JwtAuthFilter`)

On every request with an `Authorization: Bearer` header:
1. Parse the JWT.
2. Load the `User` row by email.
3. Validate ALL of:
   - `user.isActive()`
   - `role != null && role.isActive()`
   - `user.getTokenVersion() == principal.tokenVersion()`
   - `role.getName().equals(principal.role())`
   - `user.isMustChangePassword() == principal.restricted()`
4. On any failure → leave security context unauthenticated (fail closed).

## Restricted Sessions

When `mustChangePassword=true`:
- JWT issued with `restricted=true`.
- `JwtAuthFilter` grants only `ROLE_PASSWORD_CHANGE_REQUIRED`.
- All requests except `POST /api/auth/change-password` → HTTP 403 `{"error":"Password change required"}`.

## Token Versioning

`User.tokenVersion` is incremented on:
- Password change.
- Admin password reset.
- Admin role change.
- User deactivation.

Because every request compares the stored version to the JWT claim, incrementing invalidates all prior JWTs for that user. This is the session invalidation mechanism; there is no explicit token blacklist.

## Account State Checks at Login

`AuthService.login` rejects with:
- 401 "Invalid credentials" — unknown email or wrong password.
- 403 "User account is deactivated" — `active=false`.
- 403 "Assigned role is inactive" — role inactive.
- 403 "Temporary password has expired..." — `tempPasswordExpiresAt` in the past.

## Password Encoding

`BCryptPasswordEncoder`. Plaintext passwords are never stored or returned.

## Related Documents

- [security-overview.md](./security-overview.md) — Security model.
- [authorization-and-access-control.md](./authorization-and-access-control.md) — Authorization.
- [password-and-account-lifecycle.md](./password-and-account-lifecycle.md) — Temporary passwords and account activation.
- [authentication-api.md](../03-backend/authentication-api.md) — Auth endpoints.
- [authentication-architecture.md](../02-architecture/authentication-architecture.md) — Auth architecture.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/User.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/model/RoleEntity.java`
- `silo-backend/src/main/resources/application.properties` (app.jwt.*)

---
*End of document. Classification: SECURITY — JWT and authentication.*