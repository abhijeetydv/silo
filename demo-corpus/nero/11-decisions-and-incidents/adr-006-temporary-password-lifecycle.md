---
title: "ADR-006: Temporary Password Lifecycle"
document_id: "NERO-11-006"
access_role: "SECURITY"
tenant_id: "nero"
---

# ADR-006: Temporary Password Lifecycle

## Status

**Verified.** Temporary passwords are generated on user creation and reset, valid 48 hours, forcing a password change on first login.

## Context

New users and password-reset targets need an initial credential they must change before using the system normally.

## Decision

- `AdminUserService.createUser` generates a 16-character temporary password (`TemporaryPasswordGenerator`), sets `mustChangePassword=true`, `tempPasswordExpiresAt = now + 48h`, `tokenVersion=0`.
- `AdminUserService.resetPassword` generates a new temporary password and increments `tokenVersion`.
- Login with a temp password issues a `restricted=true` JWT; the holder may only call `POST /api/auth/change-password`.
- Successful password change clears `mustChangePassword`, clears `tempPasswordExpiresAt`, increments `tokenVersion`, and issues an unrestricted JWT.
- If 48h elapse, login is rejected ("Temporary password has expired").

## Consequences

### Positive
- Temp passwords are single-use (forced change).
- Token version invalidation logs out any sessions using the temp-password JWT.
- 48h TTL limits the window of exposure.

### Negative
- The temp password is shown to the admin exactly once; if lost, an admin must reset it.
- No self-service temp-password recovery.

## Related Documents

- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md)
- [authentication-and-jwt.md](../06-security/authentication-and-jwt.md)
- [authentication-api.md](../03-backend/authentication-api.md)
- [admin-user-api.md](../03-backend/admin-user-api.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AdminUserService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/TemporaryPasswordGenerator.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/resources/db/migration/V5__temporary_passwords.sql`

---
*End of document. Classification: SECURITY — ADR. Verified against implementation.*