---
document_id: DOC-030
title: Authentication Errors — Troubleshooting Guide
version: 1.2
last_updated: 2026-12-24
owner: Security Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: troubleshooting
status: active
---

# Authentication Errors — Troubleshooting Guide

## Purpose

Provide step-by-step troubleshooting for common authentication failures in Nexora Cloud. Covers JWT validation failures, expired refresh tokens, invalid signatures, issuer/audience mismatches, and authorization errors. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Entry Point

Users or services report:
- HTTP 401 Unauthorized on API requests
- HTTP 403 Forbidden for an authenticated user
- Login failures
- Refresh token failures

## Scenario 1: HTTP 401 Despite a Valid-Looking JWT

### Problem

A client presents a JWT that appears well-formed but receives HTTP 401 Unauthorized.

### Symptoms

- Client receives `401 Unauthorized` with code `UNAUTHORIZED`.
- API Gateway logs show `JWT validation failed`.
- The token decodes correctly on jwt.io (example only).

### Possible Causes

1. Token expired (`exp` claim in the past).
2. Invalid RS256 signature (signed with wrong or rotated key).
3. Issuer (`iss`) mismatch — not `https://auth.nexora.example.com`.
4. Audience (`aud`) mismatch — not `nexora-cloud`.
5. Token revoked (jti in Redis blocklist).
6. Clock skew between client and server.

### Diagnostic Commands

Decode the token header and payload (example only, never paste production tokens):

```bash
# Decode JWT header and payload (illustrative)
echo "<BASE64URL_HEADER>" | base64 -d | jq .
echo "<BASE64URL_PAYLOAD>" | base64 -d | jq .
```

Check API Gateway logs:

```bash
kubectl logs -n nexora-production deployment/api-gateway --tail=100 | grep -i "jwt\|401\|unauthorized"
```

Example illustrative log:

```json
{
  "timestamp": "2026-12-24T10:30:00Z",
  "level": "WARN",
  "service": "api-gateway",
  "message": "JWT validation failed: expired token",
  "correlationId": "req_123456",
  "tenantId": "tenant_1001",
  "reason": "EXPIRED"
}
```

Check Redis blocklist:

```bash
# Check if token JTI is revoked (example key pattern)
kubectl exec -n nexora-production redis-master -- redis-cli GET "nexora:auth:token:<jtiHash>"
```

### Step-by-Step Resolution

1. Ask the client to log in again to obtain a fresh access token.
2. Verify the system clock on the client and server are synchronized (NTP).
3. If the issue persists across multiple clients, check the JWT signing key rotation status:
   - Confirm the public key in service config matches the `kid` in the token.
   - If a rotation is in progress, ensure both old and new public keys are configured.
4. Check if the token's `jti` is in the Redis revocation list.
5. If the token was issued before a key rotation, it may be unverifiable; the client must re-authenticate.

### Expected Result

Client receives a new access token after re-login; subsequent API requests return 200 OK.

### Escalation Conditions

- Multiple tenants report 401 simultaneously → possible signing key misconfiguration; escalate to Security Engineering.
- 401 persists after re-login → possible Authentication Service outage; check `auth-service` health.

### Related Documents

- `architecture/authentication-architecture.md` — JWT claims and validation
- `security/jwt-security.md` — JWT signing and revocation
- `api/authentication-api.md` — Authentication API

---

## Scenario 2: HTTP 403 for an Authorized User

### Problem

An authenticated user (valid JWT) receives HTTP 403 Forbidden when accessing an endpoint they should be allowed to use.

### Symptoms

- Request returns `403 Forbidden` with code `FORBIDDEN`.
- User's JWT contains the expected roles.
- API Gateway or service logs show `Access denied`.

### Possible Causes

1. User's role in JWT does not include the required role (e.g., endpoint requires `ADMIN`, user has `USER`).
2. Missing permission claim (e.g., `payments:refund`).
3. Tenant mismatch — user belongs to a different tenant than the resource.
4. RBAC policy recently changed and the user's token was issued before the change.
5. `TenantContext` not set correctly in the downstream service.

### Diagnostic Commands

Decode the JWT to inspect roles and tenant:

```bash
echo "<BASE64URL_PAYLOAD>" | base64 -d | jq '.roles, .tenant_id, .permissions'
```

Check service logs for authorization decisions:

```bash
kubectl logs -n nexora-production deployment/order-service --tail=100 | grep -i "forbidden\|access.denied\|403"
```

Example illustrative log:

```json
{
  "timestamp": "2026-12-24T10:35:00Z",
  "level": "WARN",
  "service": "order-service",
  "message": "Access denied: required role ADMIN, user has USER",
  "correlationId": "req_789",
  "tenantId": "tenant_1001",
  "userId": "usr_10023",
  "requiredRole": "ADMIN"
}
```

### Step-by-Step Resolution

1. Confirm the user's roles and permissions in the JWT match the endpoint requirements (`security/role-based-access-control.md`).
2. If the user's role is incorrect, update their role via `PATCH /api/v1/users/{userId}/role` (requires `ADMIN`).
3. Ask the user to log out and log in again to obtain a refreshed token with the new roles.
4. If the issue is tenant-related, verify the resource's `tenant_id` matches the user's `tenant_id` claim.
5. If RBAC policy changed, all affected users must re-authenticate; access tokens are cached for 15 minutes max.

### Expected Result

User receives 200 OK after role correction and re-authentication.

### Escalation Conditions

- 403 affects an entire tenant → possible tenant misconfiguration; escalate to Security Engineering.
- Role changes not reflected after re-login → possible JWT claim mapping issue in Authentication Service.

### Related Documents

- `security/role-based-access-control.md` — RBAC model and permissions
- `api/user-api.md` — User role management

---

## Scenario 3: Expired Refresh Token

### Problem

A client attempts to refresh an access token but the refresh token is expired.

### Symptoms

- `POST /api/v1/auth/refresh` returns `401 UNAUTHORIZED`.
- Error message: "Refresh token expired" or "Invalid refresh token."
- User must log in again with username and password.

### Possible Causes

1. Refresh token exceeded its 7-day lifetime.
2. Refresh token was revoked (logout or security action).
3. Database query for the refresh token failed (transient).

### Diagnostic Steps

1. Check the `refresh_tokens` table for the user's token:

```sql
-- Connect to auth_schema (example only)
SELECT token_id, user_id, expires_at, revoked, created_at
FROM auth_schema.refresh_tokens
WHERE user_id = 'usr_10023'
ORDER BY created_at DESC
LIMIT 5;
```

2. Check Authentication Service logs:

```bash
kubectl logs -n nexora-production deployment/auth-service --tail=100 | grep -i "refresh\|expired"
```

### Step-by-Step Resolution

1. Inform the user their refresh token has expired (7-day limit).
2. Ask the user to log in again with email and password to obtain new access and refresh tokens.
3. If the token expired before 7 days, check if it was revoked (security action).
4. If database query errors appear, investigate `troubleshooting/database-errors.md`.

### Expected Result

User logs in and receives a new access token (15 min) and refresh token (7 days).

### Escalation Conditions

- Refresh tokens expire prematurely for many users → possible clock or TTL misconfiguration; escalate to Security Engineering.

### Related Documents

- `architecture/authentication-architecture.md` — Token lifetimes
- `security/jwt-security.md` — Refresh token storage

---

## Scenario 4: Invalid JWT Signature

### Problem

A JWT's cryptographic signature cannot be verified.

### Symptoms

- API Gateway logs show `JWT validation failed: invalid signature`.
- All authenticated endpoints return 401 for tokens from a particular issuer.
- Token decodes but signature verification fails.

### Possible Causes

1. Token signed with a different private key than the configured public key (key rotation in progress).
2. Token was tampered with after issuance.
3. Service configured with the wrong public key.
4. `kid` in token header does not match any configured key.

### Diagnostic Steps

1. Check the `kid` in the token header against configured keys:

```json
// Token header
{ "alg": "RS256", "typ": "JWT", "kid": "nexora-auth-v2" }
```

2. Verify Authentication Service is using the expected signing key.
3. Check service logs for key resolution errors:

```bash
kubectl logs -n nexora-production deployment/api-gateway --tail=100 | grep -i "signature\|kid\|key"
```

### Step-by-Step Resolution

1. Confirm the service has the public key matching the token's `kid`.
2. If key rotation is in progress, ensure both old and new public keys are loaded.
3. Ask the client to re-authenticate to obtain a token signed with the current key.
4. If tokens are being tampered with, investigate potential key compromise and rotate keys immediately.

### Expected Result

New tokens verify successfully; 401 errors resolve.

### Escalation Conditions

- Signature failures across all services → possible signing key compromise; escalate immediately to Security Engineering.

### Related Documents

- `security/jwt-security.md` — Key rotation and signing
- `architecture/authentication-architecture.md` — JWT validation

---

## Scenario 5: Incorrect Issuer or Audience

### Problem

JWT validation fails because `iss` or `aud` claims do not match expected values.

### Symptoms

- Validation logs show `issuer validation failed` or `audience validation failed`.
- Expected `iss`: `https://auth.nexora.example.com`
- Expected `aud`: `nexora-cloud`

### Possible Causes

1. Token issued by a different environment (e.g., staging token used against production).
2. Misconfigured issuer or audience in Authentication Service.
3. Service configured with wrong expected issuer/audience.

### Diagnostic Steps

1. Decode the token and inspect `iss` and `aud`:

```bash
echo "<BASE64URL_PAYLOAD>" | base64 -d | jq '{iss, aud}'
```

2. Compare with expected values.

### Step-by-Step Resolution

1. If the token is from a different environment, ask the client to log in to the correct environment.
2. Verify Authentication Service configuration matches expected `iss` and `aud`.
3. Verify all services are configured with the same expected values.

### Expected Result

Tokens from the correct environment validate successfully.

### Escalation Conditions

- Cross-environment token confusion affecting production → possible configuration drift; escalate to Security Engineering.

---

## General Authentication Health Check

```bash
# Check Authentication Service health
curl -s https://api.nexora.example.com/api/v1/auth/validate \
  -H "Authorization: Bearer <accessToken>" \
  -H "X-Correlation-Id: health-check-001" | jq .

# Expected (valid token):
# { "valid": true, "userId": "...", "tenantId": "...", ... }
```

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-25 | Security Engineering | Initial authentication troubleshooting |
| 1.1 | 2026-11-30 | Security Engineering | Added 403 and refresh token scenarios |
| 1.2 | 2026-12-24 | Security Engineering | Added diagnostic commands and log examples |