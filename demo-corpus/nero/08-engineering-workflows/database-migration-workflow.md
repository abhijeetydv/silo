---
title: "Database Migration Workflow"
document_id: "NERO-08-006"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Database Migration Workflow

## Purpose and Audience

This document describes how Silo manages database schema changes via Flyway.

**Audience:** Backend and DevOps engineers.

**Access role:** DEVOPS. Database migration operations.

## Migration Rules

- Migrations live in `silo-backend/src/main/resources/db/migration/`.
- Named `V<N>__description.sql`, applied in version order.
- Never edit an applied migration.
- `spring.flyway.clean-disabled=true` prevents `flyway clean`.
- `spring.jpa.hibernate.ddl-auto=validate` fails startup if entities drift from schema.

## Adding a Migration

1. Create `V<N>__description.sql` with `N` greater than the current highest version (currently 5).
2. Test against a throwaway database (not `silo_db`, not `silo_test_db` unless running the guarded test profile).
3. Review with the backend team and, for security-relevant schema, a security engineer.
4. Merge and deploy; Flyway applies it on startup.

## Current Migrations

| Version | Name | Purpose |
|---|---|---|
| V1 | baseline | Initial schema (users, documents, conversations, messages, vector_store) |
| V2 | sync_baseline_schema | Idempotent conversation/table/FK sync |
| V3 | dynamic_roles_and_hierarchy | Roles table, role_hierarchy DAG, replace string role columns with FKs |
| V4 | account_lifecycle | `active`, timestamps; ON DELETE SET NULL for uploads/conversations |
| V5 | temporary_passwords | `must_change_password`, `temp_password_expires_at` |

## Test Database

Migrations run against `silo_test_db` during tests. The `TestProfileDatabaseGuard` prevents tests from connecting to `silo_db`.

## Related Documents

- [migration-history.md](../05-database/migration-history.md) — Migration chronology.
- [database-schema.md](../05-database/database-schema.md) — Schema definitions.
- [database-architecture.md](../02-architecture/database-architecture.md) — Database architecture.
- [data-retention-and-deletion.md](../05-database/data-retention-and-deletion.md) — Retention.

## Source Paths

- `silo-backend/src/main/resources/db/migration/`
- `silo-backend/src/test/resources/application-test.properties`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`

---
*End of document. Classification: DEVOPS — database migration workflow.*