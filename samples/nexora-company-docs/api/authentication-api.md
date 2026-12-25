---
document_id: DOC-017
title: Authentication API
version: 1.2
last_updated: 2026-12-24
owner: Security Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: api
status: active
---

# Authentication API

## Purpose

Document the Authentication Service API contract for user registration, login, token refresh, logout, and password reset. Base URL: `https://api.nexora.example.com/api/v1/auth`.

## Service Overview

- **Service:** Authentication Service (`auth-service`)
- **Owner:** Security Engineering
- **Database schema:** `auth_schema` (`users`, `refresh_tokens`, `password_reset_tokens`)
- **Port:** 8081
- **Authentication:** Public endpoints (login, register) require no token; all other endpoints require a valid JWT.

## Endpoints

### 1. POST /api/v1/auth/register

Register a new user and create a tenant if one does not exist.

**Authentication:** None  
**Required roles:** None  
**Rate limit:** 10 req/min per IP

**Request body:**

```json
{
  "email": "admin@example.com",
  "password": "Str0ngP@ssw0rd!",
  "firstName": "Jane",
  "lastName": "Doe",
  "organizationName": "Acme Corp",
  "tenantId": "tenant_1001"
}
```

**Validation rules:**
- `email`: required, valid email format, unique.
- `password`: required, min 8 characters, at least one uppercase, one lowercase, one digit, one special character.
- `firstName`, `lastName`: required, min 1, max 50 characters.
- `organizationName`: required, min 1, max 100 characters.
- `tenantId`: optional UUID; if omitted, a new tenant is created.

**Success response (201 Created):**

```json
{
  "userId": "usr_10023",
  "email": "admin@example.com",
  "tenantId": "tenant_1001",
  "role": "ADMIN",
  "status": "ACTIVE",
  "message": "User registered successfully"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 409 | `CONFLICT` | Email already registered |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/auth/register \
  -H "Content-Type: application/json" \
  -H "X-Correlation-Id: req_111" \
  -d '{"email":"admin@example.com","password":"Str0ngP@ssw0rd!","firstName":"Jane","lastName":"Doe","organizationName":"Acme Corp"}'
```

### 2. POST /api/v1/auth/login

Authenticate a user and issue an access token and refresh token.

**Authentication:** None  
**Required roles:** None  
**Rate limit:** 10 req/min per IP

**Request body:**

```json
{
  "email": "admin@example.com",
  "password": "Str0ngP@ssw0rd!"
}
```

**Success response (200 OK):**

```json
{
  "accessToken": "eyJhbGciOiJSUzI1NiIsInR5cCI6...",
  "refreshToken": "refresh_abc123def456",
  "expiresIn": 900,
  "tokenType": "Bearer"
}
```

- `expiresIn` is in seconds (15 minutes = 900 seconds).

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Invalid credentials |
| 400 | `VALIDATION_ERROR` | Missing email or password |
| 423 | `ACCOUNT_LOCKED` | Account locked due to failed attempts |
| 429 | `TOO_MANY_REQUESTS` | Rate limit exceeded |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -H "X-Correlation-Id: req_222" \
  -d '{"email":"admin@example.com","password":"Str0ngP@ssw0rd!"}'
```

### 3. POST /api/v1/auth/refresh

Exchange a refresh token for a new access token.

**Authentication:** None (uses refresh token in body)  
**Required roles:** None  
**Rate limit:** 20 req/min per IP

**Request body:**

```json
{
  "refreshToken": "refresh_abc123def456"
}
```

**Success response (200 OK):**

```json
{
  "accessToken": "eyJhbGciOiJSUzI1NiIsInR5cCI6...",
  "refreshToken": "refresh_xyz789uvw012",
  "expiresIn": 900,
  "tokenType": "Bearer"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Invalid or expired refresh token |
| 400 | `VALIDATION_ERROR` | Missing refresh token |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/auth/refresh \
  -H "Content-Type: application/json" \
  -H "X-Correlation-Id: req_333" \
  -d '{"refreshToken":"refresh_abc123def456"}'
```

### 4. POST /api/v1/auth/logout

Invalidate the current access token and refresh token.

**Authentication:** Yes (Bearer JWT)  
**Required roles:** Any authenticated user  
**Rate limit:** 20 req/min per tenant

**Request headers:**

- `Authorization: Bearer <accessToken>`
- `X-Correlation-Id: req_444`

**Success response (200 OK):**

```json
{
  "message": "Logged out successfully"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/auth/logout \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "X-Correlation-Id: req_444"
```

### 5. POST /api/v1/auth/password-reset/request

Request a password reset. Sends a reset link via email.

**Authentication:** None  
**Required roles:** None  
**Rate limit:** 5 req/min per IP per email

**Request body:**

```json
{
  "email": "admin@example.com"
}
```

**Success response (200 OK):**

```json
{
  "message": "If an account exists for this email, a password reset link has been sent"
}
```

The response is identical whether or not the email exists (user enumeration prevention).

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Missing or invalid email |
| 429 | `TOO_MANY_REQUESTS` | Rate limit exceeded |

### 6. POST /api/v1/auth/password-reset/confirm

Confirm a password reset using the time-limited token.

**Authentication:** None  
**Required roles:** None  
**Rate limit:** 10 req/min per IP

**Request body:**

```json
{
  "token": "reset_token_xyz789",
  "newPassword": "NewStr0ngP@ssw0rd!"
}
```

**Validation rules:**
- `token`: required, valid, not expired (1-hour lifetime), single-use.
- `newPassword`: required, meets password complexity policy.

**Success response (200 OK):**

```json
{
  "message": "Password reset successfully"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Invalid or expired token |
| 410 | `TOKEN_USED` | Reset token already used |

### 7. GET /api/v1/auth/validate

Validate a JWT access token (used by API Gateway and services).

**Authentication:** Yes (Bearer JWT)  
**Required roles:** Internal service-to-service  
**Rate limit:** 100 req/min per tenant

**Query parameters:** None

**Success response (200 OK):**

```json
{
  "valid": true,
  "userId": "usr_10023",
  "tenantId": "tenant_1001",
  "roles": ["USER", "MANAGER"],
  "permissions": ["orders:read", "orders:write"],
  "expiresAt": "2026-12-24T10:45:00Z"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Token invalid or expired |

## Token Lifetimes

| Token | Lifetime | Storage |
|-------|----------|---------|
| Access token (JWT) | 15 minutes | Client-side (stateless) |
| Refresh token | 7 days | PostgreSQL (`refresh_tokens` table) |
| Password reset token | 1 hour | PostgreSQL (`password_reset_tokens` table) |

## Security Notes

- Access tokens are signed with RS256 (asymmetric); the private key is held only by the Authentication Service.
- Passwords are hashed with BCrypt (cost factor 12).
- Password reset responses do not reveal whether an email exists.
- Refresh tokens are stored as hashes in the database.
- All endpoints require `X-Correlation-Id` for tracing.

## Related Documents

- `architecture/authentication-architecture.md` — JWT and authentication architecture
- `security/jwt-security.md` — JWT implementation details
- `security/role-based-access-control.md` — RBAC model
- `api/api-conventions.md` — General API conventions

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-05 | Security Engineering | Initial authentication API |
| 1.1 | 2026-11-10 | Security Engineering | Added validate endpoint and rate limits |
| 1.2 | 2026-12-24 | Security Engineering | Added security notes and token lifetimes table |