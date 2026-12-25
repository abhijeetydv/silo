---
document_id: DOC-014
title: Authentication Architecture — JWT, Tokens, and Tenant Context
version: 1.2
last_updated: 2026-12-24
owner: Security Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: architecture
status: active
---

# Authentication Architecture — JWT, Tokens, and Tenant Context

## Purpose

Describe the authentication and token architecture for Nexora Cloud, including JWT format, signing algorithm, token lifetimes, refresh token storage, password hashing, and tenant context propagation. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Token Configuration

| Parameter | Value | Notes |
|-----------|-------|-------|
| Access token type | JWT (RS256) | Asymmetric RSA signature with SHA-256 |
| Access token lifetime | 15 minutes | Short-lived; stateless validation |
| Refresh token lifetime | 7 days | Stored in PostgreSQL (`refresh_tokens` table) |
| Refresh token storage | PostgreSQL | Never in JWT; revocable |
| Password hashing | BCrypt | Cost factor 12 |
| Password reset token lifetime | 1 hour | Time-limited, single-use |
| Signing key | RSA 2048-bit private key | Stored in AWS Secrets Manager |
| Verification key | RSA 2048-bit public key | Distributed to services via config |
| Issuer (`iss`) | `https://auth.nexora.example.com` | Validated by all services |
| Audience (`aud`) | `nexora-cloud` | Validated by all services |

> **Security note:** Never document actual private keys, signing keys, or secrets. Configuration examples use placeholder values such as `nexora-auth-signing-key-v1`.

## JWT Access Token Structure

### Header

```json
{
  "alg": "RS256",
  "typ": "JWT",
  "kid": "nexora-auth-v1"
}
```

### Payload (Claims)

| Claim | Type | Description | Example |
|-------|------|-------------|---------|
| `sub` | String | User ID (UUID) | `usr_10023` |
| `iss` | String | Issuer | `https://auth.nexora.example.com` |
| `aud` | String | Audience | `nexora-cloud` |
| `exp` | Number | Expiration (Unix epoch) | `1798153800` |
| `iat` | Number | Issued at (Unix epoch) | `1798152900` |
| `jti` | String | JWT unique ID | `jti_abc123` |
| `tenant_id` | String | Tenant UUID | `tenant_1001` |
| `roles` | Array[String] | User roles within tenant | `["USER", "MANAGER"]` |
| `permissions` | Array[String] | Granular permissions | `["orders:read", "orders:write"]` |
| `scope` | String | OAuth2 scope | `openid profile email` |

### Example JWT Payload (decoded, illustrative)

```json
{
  "sub": "usr_10023",
  "iss": "https://auth.nexora.example.com",
  "aud": "nexora-cloud",
  "exp": 1798153800,
  "iat": 1798152900,
  "jti": "jti_abc123def456",
  "tenant_id": "tenant_1001",
  "roles": ["USER", "MANAGER"],
  "permissions": ["orders:read", "orders:write", "payments:read"],
  "scope": "openid profile email"
}
```

## Authentication Flow

### 1. Login

1. Client submits `POST /api/v1/auth/login` with email and password.
2. Authentication Service verifies credentials against `users` table (BCrypt comparison).
3. On success:
   - Generate JWT access token (15-minute expiry) with claims above.
   - Generate refresh token, store hash in `refresh_tokens` table with 7-day expiry.
   - Return access token and refresh token to client.

### 2. Accessing a Protected Resource

1. Client sends request with `Authorization: Bearer <accessToken>`.
2. API Gateway extracts the JWT and validates signature using the public key.
3. API Gateway validates `iss`, `aud`, and `exp` claims.
4. API Gateway extracts `tenant_id`, `roles`, and `permissions` and propagates them downstream via headers:
   - `X-Tenant-Id: tenant_1001`
   - `X-User-Roles: USER,MANAGER`
   - `X-User-Id: usr_10023`
   - `X-Correlation-Id: req_<uuid>`
5. Backend service sets `TenantContext` from `X-Tenant-Id` and enforces authorization.

### 3. Token Refresh

1. Client sends `POST /api/v1/auth/refresh` with refresh token.
2. Authentication Service looks up refresh token hash in `refresh_tokens` table.
3. If valid and not expired:
   - Issue new access token (15-minute expiry).
   - Optionally rotate the refresh token (invalidate old, issue new).
4. Return new access token.

### 4. Logout

1. Client sends `POST /api/v1/auth/logout` with access token.
2. Authentication Service adds the access token `jti` to a revocation list (cached in Redis with TTL equal to remaining access token lifetime).
3. Refresh token is invalidated in the database.

### 5. Password Reset

1. Client requests `POST /api/v1/auth/password-reset/request` with email.
2. Authentication Service generates a time-limited reset token (1-hour expiry), stores it in `password_reset_tokens` table, and sends reset email via Notification Service.
3. Client submits `POST /api/v1/auth/password-reset/confirm` with reset token and new password.
4. Authentication Service validates the reset token, hashes the new password with BCrypt, updates the user record, and invalidates the reset token.

## Tenant Context Propagation

The `TenantContext` is a thread-local holder populated by a Spring Security filter on each request:

```java
public class TenantContext {
    private static final ThreadLocal<String> currentTenant = new ThreadLocal<>();
    
    public static void setTenant(String tenantId) {
        currentTenant.set(tenantId);
    }
    
    public static String getTenant() {
        return currentTenant.get();
    }
    
    public static void clear() {
        currentTenant.remove();
    }
    
    public static String requireTenant() {
        String tenantId = getTenant();
        if (tenantId == null) {
            throw new TenantIsolationException("Tenant context is missing");
        }
        return tenantId;
    }
}
```

Every repository query must call `TenantContext.requireTenant()` and append `WHERE tenant_id = ?` to ensure tenant isolation.

## Token Validation by Services

Services other than the Authentication Service validate JWTs locally using the public key:

1. Extract token from `Authorization` header.
2. Verify RS256 signature with the configured public key.
3. Validate `iss`, `aud`, and `exp`.
4. Extract `tenant_id`, `roles`, `permissions`.
5. Cache validation result in Redis (`nexora:auth:token:<hash>`) for 15 minutes to avoid repeated signature verification.

## Revocation

- **Access tokens:** Short-lived (15 minutes); revocation via Redis-based blocklist with TTL.
- **Refresh tokens:** Stored in PostgreSQL; revoked by deleting or marking the row. Logout invalidates the refresh token.
- **Password reset tokens:** Single-use; invalidated after successful reset or after 1-hour expiry.

## Security Considerations

- Access tokens are signed with RS256 (asymmetric); the private key never leaves the Authentication Service.
- Passwords are hashed with BCrypt (cost 12); never stored in plain text.
- Refresh tokens are stored as hashes in PostgreSQL; the plaintext refresh token is only shown to the client once (at issuance).
- All sensitive configuration (private key, database credentials) is stored in AWS Secrets Manager and injected at runtime via environment variables.
- JWTs contain no sensitive personal data (no email, no PII in the token payload).
- `tenant_id` in the JWT is the authoritative source for tenant isolation; clients cannot override it.

## Related Documents

- `security/jwt-security.md` — Detailed JWT implementation and rotation
- `security/role-based-access-control.md` — RBAC model
- `security/secrets-management.md` — Secrets storage (RESTRICTED)
- `api/authentication-api.md` — Authentication API contract
- `architecture/event-driven-architecture.md` — Kafka events with tenantId

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-05 | Security Engineering | Initial authentication architecture |
| 1.1 | 2026-11-10 | Security Engineering | Added tenant context and token validation details |
| 1.2 | 2026-12-24 | Security Engineering | Added revocation and security considerations |