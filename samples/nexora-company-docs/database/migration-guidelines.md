---
document_id: DOC-025
title: Database Migration Guidelines — Flyway
version: 1.1
last_updated: 2026-12-24
owner: Database Administration
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: database
status: active
---

# Database Migration Guidelines — Flyway

## Purpose

Define the process for managing database schema changes using Flyway. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Migration Tool

- **Tool:** Flyway (community edition)
- **Integration:** Spring Boot auto-configuration; migrations run on service startup
- **Location:** `services/<service>/src/main/resources/db/migration/`
- **Validation mode:** `ddl-auto: validate` (Hibernate validates; does not create/alter)

## Migration Naming Convention

Flyway migration files follow the pattern:

```
V<version>__<description>.sql
```

Examples:
- `V1__create_tenants_table.sql`
- `V2__add_user_profiles.sql`
- `V3__create_orders_and_items.sql`
- `V4__add_payment_idempotency_keys.sql`

Repeatable migrations (rarely used) follow `R__<description>.sql`.

## Version Numbering

- Versions are decimal (e.g., `1`, `2`, `1.1`, `1.2`).
- Each service maintains its own version sequence within its schema.
- Never reuse a version number after it has been applied to any environment.
- For coordinated cross-service changes, agree on a deployment order and apply migrations service-by-service.

## Migration Rules

1. **Immutable after deployment:** Once a migration file is applied to any environment (dev, staging, production), it must never be edited or deleted.
2. **Additive changes only:** New changes are new `V__` files. Do not modify existing applied migrations.
3. **One logical change per file:** Keep migrations small and focused.
4. **No `DROP TABLE` without DBA review:** Destructive changes require Database Administration approval and a rollback plan.
5. **Test on dev first:** All migrations must be applied and validated in dev before staging/production.
6. **Checksum validation:** Flyway validates checksums on startup; a changed migration file causes startup failure.

## Example Migration

```sql
-- V4__add_payment_idempotency_keys.sql
CREATE TABLE payment_schema.idempotency_keys (
    key_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    idempotency_key VARCHAR(255) NOT NULL UNIQUE,
    response_body JSONB,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX idx_idempotency_keys_key ON payment_schema.idempotency_keys(idempotency_key);
CREATE INDEX idx_idempotency_keys_expires ON payment_schema.idempotency_keys(expires_at);
```

## Migration Execution

### Local Development

Migrations run automatically when the service starts via Spring Boot + Flyway. To reset the local database:

```bash
docker compose down -v
docker compose up -d
```

### Staging and Production

Migrations are applied as part of the CD pipeline (`cd.yml`) before the new service version is deployed:

1. CI builds the Docker image.
2. CD pipeline runs Flyway `migrate` against the target environment.
3. If migration succeeds, the new service version is deployed.
4. If migration fails, the pipeline halts and the deployment is rolled back.

### Manual Migration (Emergency)

Only Database Administration may run migrations manually:

```bash
# Example only - not for production use without approval
mvn flyway:migrate -Dflyway.url=... -Dflyway.user=... -Dflyway.password=...
```

## Rollback Strategy

Flyway community edition does not support automatic `undo` migrations. Rollback options:

1. **Forward fix:** Apply a new migration that corrects the issue.
2. **Restore from backup:** Restore RDS snapshot from before the migration (point-in-time recovery).
3. **Manual SQL:** DBA-run SQL to reverse changes (requires change approval).

## Schema Drift Prevention

- `ddl-auto: validate` prevents Hibernate from altering the schema at runtime.
- Any schema change outside Flyway (e.g., manual `ALTER TABLE`) is detected as drift and must be reconciled.
- Quarterly schema audit compares RDS schema against migration files.

## Related Documents

- `database/database-architecture.md` — Database architecture
- `database/database-schema.md` — Table definitions
- `devops/rollback-procedures.md` — Rollback procedures including database rollback
- `incidents/production-runbook.md` — Production incident procedures

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-01 | Database Administration | Initial migration guidelines |
| 1.1 | 2026-12-24 | Database Administration | Added rollback strategy and schema drift |