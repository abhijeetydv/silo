---
title: "Authentication Troubleshooting"
document_id: "NERO-10-004"
access_role: "SUPPORT"
tenant_id: "nero"
---

# Authentication Troubleshooting

## Purpose and Audience

This document describes how to troubleshoot authentication and session issues.

**Audience:** Support engineers (user-facing troubleshooting).

**Access role:** SUPPORT. User-facing authentication troubleshooting.

## Login Issues

| Symptom | Likely cause | Action |
|---|---|---|
| 401 "Invalid credentials" | Wrong email/password | Verify credentials; email is case-insensitive (normalized to lowercase) |
| 403 "User account is deactivated" | `active=false` | Contact admin to reactivate |
| 403 "Assigned role is inactive" | Role inactive | Contact admin to activate role or assign a different role |
| 403 "Temporary password has expired" | `tempPasswordExpiresAt` in past | Contact admin to reset the password |

## Restricted Session (Must Change Password)

| Symptom | Likely cause | Action |
|---|---|---|
| 403 "Password change required" on any endpoint except change-password | `mustChangePassword=true` | User must call `POST /api/auth/change-password` with current temp password |

## Session Expiry

| Symptom | Likely cause | Action |
|---|---|---|
| Frontend redirects to login with "Session expired" | Session expired (24h default) or invalidated by an admin action | Sign in again; if recurring, check whether password or role was changed by an admin |

## Session Invalidation

An admin password reset, role change, or deactivation invalidates all existing sessions for that user. Users must sign in again.

## Frontend Debugging

- Have the user sign out and sign back in if session state appears stale.
- Check browser DevTools Network tab for 401/403 responses.
- `extractApiError` normalizes backend error messages.

## Related Documents

- [authentication-and-jwt.md](../06-security/authentication-and-jwt.md)
- [password-and-account-lifecycle.md](../06-security/password-and-account-lifecycle.md)
- [authentication-api.md](../03-backend/authentication-api.md)
- [authentication-and-session-management.md](../04-frontend/authentication-and-session-management.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-frontend/src/api/client.js`
- `silo-frontend/src/components/AuthForm.jsx`
- `silo-frontend/src/components/ChangePasswordForm.jsx`

---
*End of document. Classification: SUPPORT — authentication troubleshooting.*