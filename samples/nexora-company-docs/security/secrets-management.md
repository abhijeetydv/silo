---
document_id: DOC-029
title: Secrets Management
version: 1.1
last_updated: 2026-12-24
owner: Security Engineering
classification: RESTRICTED
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: security
status: active
---

# Secrets Management

## Purpose

Describe how Nexora Cloud manages secrets (database credentials, JWT signing keys, API keys, encryption keys). This document is RESTRICTED and restricted to BACKEND and ADMIN roles.

> **Important:** No actual secrets, private keys, passwords, or production credentials are documented here. All examples use clearly fictional placeholder values.

## Secret Store

- **Primary store:** AWS Secrets Manager
- **Region:** `ap-south-1` (Mumbai)
- **Replication:** Secrets replicated to `ap-southeast-1` for disaster recovery
- **Rotation:** Automatic rotation where supported (RDS credentials); manual rotation for signing keys

## Secret Categories

| Secret Type | Example Key Name (fictional) | Rotation | Consumer |
|-------------|------------------------------|----------|----------|
| Database credentials | `nexora/prod/db/order-service` | Automatic (30 days) | Order Service |
| JWT signing private key | `nexora/prod/jwt/signing-key` | Manual (annual or on compromise) | Authentication Service |
| Payment provider API key | `nexora/prod/payment/provider-api-key` | Manual | Payment Service |
| Email provider API key | `nexora/prod/email/provider-api-key` | Manual | Notification Service |
| Encryption key (PII field-level) | `nexora/prod/encryption/pii-key` | Manual (annual) | All services |

## Secret Injection

Secrets are injected into Kubernetes pods at runtime:

1. Secrets are stored in AWS Secrets Manager.
2. Kubernetes `ExternalSecret` resources reference AWS Secrets Manager secrets.
3. The External Secrets Operator pulls values and creates Kubernetes `Secret` objects.
4. Pods mount secrets as environment variables or files.

Example `ExternalSecret` (fictional):

```yaml
apiVersion: external-secrets.io/v1beta1
kind: ExternalSecret
metadata:
  name: order-service-db-credentials
  namespace: nexora-production
spec:
  secretStoreRef:
    name: aws-secrets-manager
    kind: ClusterSecretStore
  target:
    name: order-service-db-secret
    creationPolicy: Owner
  data:
    - secretKey: DB_USERNAME
      remoteRef:
        key: nexora/prod/db/order-service
        property: username
    - secretKey: DB_PASSWORD
      remoteRef:
        key: nexora/prod/db/order-service
        property: password
```

Application reads the secret via environment variable:

```yaml
# application.yml (example)
spring:
  datasource:
    username: ${DB_USERNAME:}
    password: ${DB_PASSWORD:}
```

## What Never Goes in Version Control

The following must never be committed to Git:

- Database passwords
- JWT private keys
- API keys and access tokens
- Production credentials
- `.env` files with real values
- `.pem`, `.key`, `.p12` files

All configuration files use placeholder values or environment variable references:

```yaml
# DO NOT commit real values:
spring.datasource.password: actual_password_123  # FORBIDDEN

# DO use placeholders:
spring.datasource.password: ${DB_PASSWORD:}  # CORRECT
```

## Secret Rotation

### RDS Database Credentials

Rotated automatically every 30 days via AWS Secrets Manager rotation Lambda. Applications receive new credentials without restart (via Kubernetes secret reload or environment variable refresh).

### JWT Signing Key

Rotated manually by Security Engineering:
1. Generate new RSA key pair.
2. Store new private key in Secrets Manager with new version.
3. Deploy Authentication Service with new signing key.
4. Keep old public key for token verification during transition.
5. Retire old key after all tokens expire (15 minutes).

### Third-Party API Keys

Rotated manually on suspicion of compromise or annually, whichever comes first.

## Access Control

| Role | Can Read Secrets | Can Rotate Secrets |
|------|-----------------|--------------------|
| `INTERN` | No | No |
| `BACKEND` | Read-only (via application, not direct) | No |
| `ADMIN` | Read (audit only) | Yes (Security Engineering only for rotation) |

Backend engineers access secrets indirectly through running applications; they do not retrieve secret values directly except during incident response under ADMIN supervision.

## Audit

All Secrets Manager access is logged via AWS CloudTrail. Alerts fire on:
- Secret accessed by an unusual principal.
- Secret value retrieved outside business hours.
- Secret deleted or disabled.

## Related Documents

- `security/security-overview.md` — Security overview
- `security/jwt-security.md` — JWT signing key
- `architecture/system-overview.md` — Network zones and secrets

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Security Engineering | Initial secrets management |
| 1.1 | 2026-12-24 | Security Engineering | Added ExternalSecret example and access matrix |