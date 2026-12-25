---
document_id: DOC-028
title: Role-Based Access Control (RBAC)
version: 1.2
last_updated: 2026-12-24
owner: Security Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: security
status: active
---

# Role-Based Access Control (RBAC)

## Purpose

Define the role-based access control model for Nexora Cloud, including documentation roles (`INTERN`, `BACKEND`, `ADMIN`) and application roles (`USER`, `MANAGER`, `ADMIN`). This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Two RBAC Contexts

Nexora maintains two separate RBAC models:

1. **Documentation RBAC** — Controls access to documents in this knowledge base (roles: `INTERN`, `BACKEND`, `ADMIN`).
2. **Application RBAC** — Controls access to Nexora Cloud features and APIs (roles: `USER`, `MANAGER`, `ADMIN`).

These are independent; a user's documentation role does not determine their application role.

## Part 1: Documentation RBAC (Knowledge Base Access)

Used by the Runbook AI RAG system for metadata-based authorization before retrieval.

### Roles

| Role | Description | Can Read | Cannot Read |
|------|-------------|----------|-------------|
| `INTERN` | New or junior engineers | All `INTERNAL` documents | `CONFIDENTIAL`, `RESTRICTED` |
| `BACKEND` | Backend engineers | `INTERNAL` + `CONFIDENTIAL` | `RESTRICTED` |
| `ADMIN` | Engineering managers, security, platform leads | All documents | None (secrets still excluded) |

### Classification Levels

| Classification | Description | Example Documents |
|----------------|-------------|-------------------|
| `INTERNAL` | General engineering information | Onboarding, architecture overview, public APIs |
| `CONFIDENTIAL` | Sensitive internal implementation details | Database schema, JWT security, troubleshooting |
| `RESTRICTED` | Operations-critical and security-restricted | Secrets management, incident response, production runbooks |

### Access Rules

- ADMIN access does not grant access to actual production secrets or credentials.
- Documents must have `allowed_roles` in YAML frontmatter consistent with this matrix.
- A document classified `CONFIDENTIAL` with `allowed_roles: [BACKEND, ADMIN]` is not accessible to `INTERN`.

## Part 2: Application RBAC (Nexora Cloud Platform)

Roles within a tenant determine what a user can do in the Nexora Cloud application.

### Roles

| Role | Description | Typical Permissions |
|------|-------------|---------------------|
| `USER` | Standard employee | Read own profile, create orders, view own orders, view own notifications |
| `MANAGER` | Team manager | All USER permissions + manage orders, view tenant reports, invite users |
| `ADMIN` | Tenant administrator | All MANAGER permissions + manage users, roles, tenant settings, refunds |

### Permissions

| Permission | USER | MANAGER | ADMIN |
|------------|------|---------|-------|
| `users:read:own` | ✅ | ✅ | ✅ |
| `users:read:all` | ❌ | ✅ | ✅ |
| `users:write` | ❌ | ❌ | ✅ |
| `users:invite` | ❌ | ✅ | ✅ |
| `orders:read:own` | ✅ | ✅ | ✅ |
| `orders:read:all` | ❌ | ✅ | ✅ |
| `orders:write` | ✅ | ✅ | ✅ |
| `orders:cancel` | ✅ | ✅ | ✅ |
| `payments:read` | ✅ | ✅ | ✅ |
| `payments:refund` | ❌ | ❌ | ✅ |
| `subscriptions:read` | ✅ | ✅ | ✅ |
| `subscriptions:write` | ❌ | ❌ | ✅ |
| `analytics:read` | ❌ | ✅ | ✅ |

### Enforcement

1. **API Gateway:** Extracts roles from JWT; enforces coarse role checks.
2. **Service layer:** Spring Security `@PreAuthorize` annotations enforce fine-grained permissions:

```java
@PreAuthorize("hasRole('ADMIN') or hasAuthority('payments:refund')")
@PostMapping("/payments/{paymentId}/refund")
public ResponseEntity<?> refundPayment(...) { ... }
```

3. **Database:** All queries filtered by `tenant_id` from `TenantContext`.

### Role Assignment

Roles are assigned within a tenant via the User API (`PATCH /api/v1/users/{userId}/role`). A tenant must always have at least one `ADMIN`; the system prevents demoting the last admin.

## Cross-Reference: Documentation Roles vs Application Roles

| Documentation Role | Typical Application Role(s) |
|--------------------|----------------------------|
| `INTERN` | `USER` (limited) |
| `BACKEND` | `USER`, `MANAGER` (application access for testing) |
| `ADMIN` | `ADMIN` (application + documentation) |

## Related Documents

- `security/security-overview.md` — Security overview
- `security/jwt-security.md` — JWT claims including roles
- `api/user-api.md` — User role management API
- `company/knowledge-index.md` — Role permissions overview

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-05 | Security Engineering | Initial RBAC model |
| 1.1 | 2026-11-20 | Security Engineering | Added application roles and permissions matrix |
| 1.2 | 2026-12-24 | Security Engineering | Added cross-reference table |