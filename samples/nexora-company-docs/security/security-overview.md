---
document_id: DOC-026
title: Security Overview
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

# Security Overview

## Purpose

Provide a high-level overview of Nexora Cloud's security architecture, including authentication, authorization, tenant isolation, data protection, network security, and security governance. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Security Principles

| Principle | Description |
|-----------|-------------|
| Defense in depth | Multiple layers of security controls (ALB WAF, API Gateway, service authorization, database isolation). |
| Zero trust | Never trust, always verify; every request is authenticated and authorized. |
| Least privilege | Users and services have minimum necessary permissions. |
| Tenant isolation | One tenant cannot access another tenant's data at any layer. |
| Auditability | All security-relevant events are logged with correlation IDs. |
| No secrets in code | All credentials stored in AWS Secrets Manager. |

## Authentication

Nexora Cloud uses JWT-based authentication managed by the Authentication Service:

- **Access tokens:** RS256-signed JWT, 15-minute lifetime, stateless validation.
- **Refresh tokens:** 7-day lifetime, stored as hashes in PostgreSQL, revocable.
- **Passwords:** BCrypt hashed (cost 12), never stored in plain text.
- **Multi-factor authentication:** Planned for Q1 2027.

See `security/jwt-security.md` and `architecture/authentication-architecture.md`.

## Authorization

Role-based access control (RBAC) with three global roles (`INTERN`, `BACKEND`, `ADMIN`) for documentation access, and service-level roles (`USER`, `MANAGER`, `ADMIN`) for application access. Permissions are enforced at the API Gateway and service level.

See `security/role-based-access-control.md`.

## Tenant Isolation

Enforced at three layers:

1. **API Gateway:** Extracts `tenantId` from JWT; rejects requests missing a valid tenant claim.
2. **Application:** `TenantContext` filter scopes all repository queries by `tenantId`.
3. **Database:** `tenant_id` column on all tenant-owned tables with supporting indexes.

See `architecture/system-overview.md` and `database/database-architecture.md`.

## Data Protection

### Encryption at Rest

- Amazon RDS storage encrypted with AWS KMS.
- Amazon S3 buckets encrypted with SSE-S3.
- EBS volumes encrypted.

### Encryption in Transit

- TLS 1.2+ terminated at the Application Load Balancer.
- Internal service communication over HTTPS within the cluster.
- Database connections use TLS.

### Sensitive Data

- Payment card numbers (PAN) and CVV are never stored.
- Passwords are BCrypt-hashed.
- Refresh tokens are stored as hashes.
- PII (email, name, address) is encrypted at rest via RDS encryption.

## Network Security

| Layer | Control |
|-------|---------|
| Edge | Application Load Balancer with WAF rules (SQL injection, XSS protection) |
| Gateway | API Gateway authenticates JWTs, rate limits per tenant |
| Services | Kubernetes network policies restrict inter-service communication |
| Database | RDS in private subnets; security group allows only application pods |
| Cache | Redis in private subnets; accessible only from application pods |
| Messaging | Kafka (MSK) in private subnets; SASL/SCRAM authentication |

## Secrets Management

All secrets (database credentials, JWT signing keys, API keys) are stored in AWS Secrets Manager and injected into Kubernetes pods as environment variables or mounted files at runtime.

See `security/secrets-management.md` (RESTRICTED).

## Security Monitoring

- Failed authentication attempts are logged and alerted.
- Rate limit violations trigger CloudWatch alarms.
- Unauthorized access attempts (403) are logged with correlation ID.
- Security events are retained for 90 days in CloudWatch Logs.

## Security Governance

- Security Engineering reviews all architecture changes affecting auth, RBAC, or secrets.
- Quarterly penetration testing by a third party.
- Annual SOC 2 Type II audit.
- Security incidents are handled per `incidents/incident-response.md`.

## Compliance

- SOC 2 Type II (in progress)
- GDPR (data residency and right-to-erasure)
- PCI DSS scope: Payment Service is in scope; raw card data is not stored

## Related Documents

- `security/jwt-security.md` — JWT implementation
- `security/role-based-access-control.md` — RBAC model
- `security/secrets-management.md` — Secrets management (RESTRICTED)
- `architecture/authentication-architecture.md` — Authentication architecture
- `incidents/incident-response.md` — Security incident response

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-01 | Security Engineering | Initial security overview |
| 1.1 | 2026-11-20 | Security Engineering | Added data protection and network security |
| 1.2 | 2026-12-24 | Security Engineering | Added compliance and governance |