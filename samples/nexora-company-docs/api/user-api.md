---
document_id: DOC-018
title: User API
version: 1.2
last_updated: 2026-12-24
owner: Backend Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: api
status: active
---

# User API

## Purpose

Document the User Service API contract for user profiles, organization membership, invitations, and role assignments. Base URL: `https://api.nexora.example.com/api/v1/users`.

## Service Overview

- **Service:** User Service (`user-service`)
- **Owner:** Backend Engineering
- **Database schema:** `user_schema` (`tenants`, `tenant_memberships`, `user_profiles`, `roles`)
- **Port:** 8082
- **Authentication:** Required (Bearer JWT) on all endpoints.
- **Tenant isolation:** All queries are scoped by `tenant_id` from the JWT claim.

## Endpoints

### 1. GET /api/v1/users/me

Retrieve the current authenticated user's profile.

**Authentication:** Yes  
**Required roles:** Any authenticated user  
**Rate limit:** 100 req/min per tenant

**Query parameters:** None

**Success response (200 OK):**

```json
{
  "userId": "usr_10023",
  "email": "jane.doe@example.com",
  "firstName": "Jane",
  "lastName": "Doe",
  "status": "ACTIVE",
  "tenantId": "tenant_1001",
  "roles": ["USER", "MANAGER"],
  "createdAt": "2026-01-15T08:30:00Z",
  "updatedAt": "2026-11-20T14:15:00Z"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 404 | `NOT_FOUND` | User profile not found |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |

**Example cURL:**

```bash
curl https://api.nexora.example.com/api/v1/users/me \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "X-Correlation-Id: req_500"
```

### 2. GET /api/v1/users/{userId}

Retrieve a user profile by ID (within the same tenant).

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `userId` | String | UUID of the user |

**Tenant isolation:** The requested `userId` must belong to the caller's tenant; otherwise returns 404.

**Success response (200 OK):**

```json
{
  "userId": "usr_10024",
  "email": "bob.smith@example.com",
  "firstName": "Bob",
  "lastName": "Smith",
  "status": "ACTIVE",
  "tenantId": "tenant_1001",
  "roles": ["USER"],
  "createdAt": "2026-02-10T10:00:00Z",
  "updatedAt": "2026-02-10T10:00:00Z"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Insufficient role |
| 404 | `NOT_FOUND` | User not found or not in same tenant |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |

### 3. GET /api/v1/users

List users within the current tenant with pagination.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Query parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `page` | Integer | 0 | Zero-based page number |
| `size` | Integer | 20 | Page size (max 100) |
| `sort` | String | `createdAt,desc` | Sort field and direction |
| `status` | String | — | Filter by user status (`ACTIVE`, `INVITED`, `SUSPENDED`, `DEACTIVATED`) |
| `role` | String | — | Filter by role |

**Success response (200 OK):** Paginated list of user profiles (see `api/api-conventions.md` pagination format).

**Example cURL:**

```bash
curl "https://api.nexora.example.com/api/v1/users?page=0&size=10&status=ACTIVE" \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "X-Correlation-Id: req_501"
```

### 4. POST /api/v1/users/invite

Invite a new user to the current tenant.

**Authentication:** Yes  
**Required roles:** `MANAGER`, `ADMIN`  
**Rate limit:** 20 req/min per tenant

**Request body:**

```json
{
  "email": "newuser@example.com",
  "firstName": "New",
  "lastName": "User",
  "role": "USER"
}
```

**Validation rules:**
- `email`: required, valid format, not already a member of the tenant.
- `firstName`, `lastName`: required, min 1, max 50.
- `role`: required, one of `USER`, `MANAGER`.

**Success response (201 Created):**

```json
{
  "invitationId": "inv_7001",
  "email": "newuser@example.com",
  "role": "USER",
  "tenantId": "tenant_1001",
  "status": "PENDING",
  "expiresAt": "2026-12-31T10:30:00Z"
}
```

**Kafka event:** Publishes `user.invited` to trigger notification email.

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Insufficient role |
| 409 | `CONFLICT` | User already invited or member |
| 422 | `UNPROCESSABLE_ENTITY` | Tenant at subscription user limit |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/users/invite \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "Content-Type: application/json" \
  -H "X-Correlation-Id: req_502" \
  -d '{"email":"newuser@example.com","firstName":"New","lastName":"User","role":"USER"}'
```

### 5. PATCH /api/v1/users/{userId}/role

Update a user's role within the tenant.

**Authentication:** Yes  
**Required roles:** `ADMIN`  
**Rate limit:** 20 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `userId` | String | UUID of the user |

**Request body:**

```json
{
  "role": "MANAGER"
}
```

**Validation rules:**
- `role`: required, one of `USER`, `MANAGER`, `ADMIN`.
- Cannot demote the last `ADMIN` in a tenant.

**Success response (200 OK):**

```json
{
  "userId": "usr_10024",
  "email": "newuser@example.com",
  "role": "MANAGER",
  "tenantId": "tenant_1001",
  "updatedAt": "2026-12-24T11:00:00Z"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Insufficient role |
| 404 | `NOT_FOUND` | User not found |
| 422 | `UNPROCESSABLE_ENTITY` | Cannot demote last admin |

### 6. PATCH /api/v1/users/{userId}/status

Activate, suspend, or deactivate a user.

**Authentication:** Yes  
**Required roles:** `ADMIN`  
**Rate limit:** 20 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `userId` | String | UUID of the user |

**Request body:**

```json
{
  "status": "SUSPENDED"
}
```

**Valid status values:** `ACTIVE`, `SUSPENDED`, `DEACTIVATED`

**Success response (200 OK):**

```json
{
  "userId": "usr_10024",
  "status": "SUSPENDED",
  "updatedAt": "2026-12-24T11:05:00Z"
}
```

### 7. GET /api/v1/tenants/{tenantId}/memberships

List all memberships for a tenant.

**Authentication:** Yes  
**Required roles:** `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `tenantId` | String | UUID of the tenant |

**Tenant isolation:** `tenantId` must match the caller's tenant.

**Success response (200 OK):**

```json
{
  "tenantId": "tenant_1001",
  "tenantName": "Acme Corp",
  "memberships": [
    { "userId": "usr_10023", "role": "ADMIN", "status": "ACTIVE" },
    { "userId": "usr_10024", "role": "USER", "status": "ACTIVE" }
  ]
}
```

## User Statuses

| Status | Description |
|--------|-------------|
| `ACTIVE` | User can log in and access the platform |
| `INVITED` | User has been invited but has not accepted |
| `SUSPENDED` | User temporarily cannot log in |
| `DEACTIVATED` | User permanently removed from tenant |

## Roles

| Role | Permissions |
|------|-------------|
| `USER` | Read own profile, create orders, view own orders |
| `MANAGER` | All USER permissions + manage orders, view tenant reports |
| `ADMIN` | All MANAGER permissions + manage users, roles, tenant settings |

## Related Documents

- `architecture/authentication-architecture.md` — JWT and tenant context
- `security/role-based-access-control.md` — RBAC model
- `api/api-conventions.md` — General API conventions
- `architecture/event-driven-architecture.md` — `user.invited` event

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-10 | Backend Engineering | Initial user API |
| 1.1 | 2026-11-20 | Backend Engineering | Added memberships and status endpoints |
| 1.2 | 2026-12-24 | Backend Engineering | Added rate limits and cURL examples |