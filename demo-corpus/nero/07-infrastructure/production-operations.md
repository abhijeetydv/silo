---
title: "Production Operations"
document_id: "NERO-07-006"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Production Operations

## Purpose and Audience

This document describes production operations for Silo: deployment, configuration, and operational procedures. Production operations are proposed, not implemented.

**Audience:** DevOps engineers and on-call staff.

**Access role:** DEVOPS. Production operations.

## Status

Silo is currently a local-development application. There is no production deployment, no CI/CD pipeline, and no on-call rotation defined in the repository. The procedures below are proposed.

## Proposed Deployment Procedure

1. Build the backend container image from `silo-backend/`.
2. Build the frontend (`npm run build`) and serve `dist/` via static hosting.
3. Provision PostgreSQL 16 with pgvector.
4. Apply Flyway migrations (automatic on backend startup).
5. Configure environment variables (`JWT_SECRET`, `GEMINI_API_KEY`, datasource, CORS origin).
6. Start the backend behind a load balancer with TLS termination.
7. Verify health: backend startup (Flyway + schema validation), database connectivity, chat smoke test.

## Configuration Management

- Secrets (`JWT_SECRET`, `GEMINI_API_KEY`, DB credentials) via a secrets manager, not `.env`.
- CORS origin updated to the production frontend URL.
- `spring.jpa.show-sql` set to `false` in production.

## Database Operations

- Migrations applied by Flyway on startup; `clean-disabled=true`.
- Backups via scheduled `pg_dump` or point-in-time recovery (proposed, not implemented).
- Role hierarchy and documents managed via the admin API (`/api/admin/roles`, `/api/admin/users`, `/api/docs`).

## Incident Response

Security incidents follow [security-incident-response.md](../06-security/security-incident-response.md). Operational incidents follow [operational-runbook.md](../10-operations/operational-runbook.md).

## Related Documents

- [deployment-architecture.md](./deployment-architecture.md) — Deployment architecture (proposed).
- [backup-and-recovery.md](./backup-and-recovery.md) — Backup procedures (proposed).
- [monitoring-and-health-checks.md](./monitoring-and-health-checks.md) — Monitoring (proposed).
- [scaling-considerations.md](./scaling-considerations.md) — Scaling (proposed).
- [operational-runbook.md](../10-operations/operational-runbook.md) — Operational runbook.
- [security-incident-response.md](../06-security/security-incident-response.md) — Security incident response.

## Source Paths

None — production operations are proposed; no operational tooling exists in the repository.

---
*End of document. Classification: DEVOPS — production operations (proposed).*