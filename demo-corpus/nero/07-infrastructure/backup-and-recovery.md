---
title: "Backup and Recovery"
document_id: "NERO-07-007"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Backup and Recovery

## Purpose and Audience

This document describes backup and recovery procedures for Silo's database. Automated backups are proposed, not implemented.

**Audience:** DevOps engineers.

**Access role:** DEVOPS. Backup and recovery.

## Status

No automated backup is configured in the repository. Backups are manual.

## Backup Procedure (Manual)

```bash
# Schema only
pg_dump -U <db_user> -d silo_db --schema-only > silo_db_schema_$(date +%F).sql

# Full (includes vector_store embeddings and role hierarchy)
pg_dump -U <db_user> -d silo_db > silo_db_full_$(date +%F).sql
```

What to back up:
- All tables, including `vector_store` (embeddings are not easily re-created without re-calling the embedding API).
- `role_hierarchy` (access rules).
- `roles`, `users`, `documents`, `conversations`, `conversation_messages`.

## Recovery Procedure

```bash
# Create/restore database
createdb -U <db_user> silo_db
psql -U <db_user> -d silo_db < silo_db_full_$(date +%F).sql
```

After restore:
- Verify Flyway schema history (`flyway_schema_history` table) if migrations were applied after the backup.
- Verify extensions: `vector`, `uuid-ossp`.
- Verify the HNSW index `spring_ai_vector_index` on `vector_store`.

## Point-in-Time Recovery

Not configured. Proposed: enable PostgreSQL WAL archiving and configure PITR.

## Retention

No automated retention policy. Backups are retained according to Nero's general data retention policy (fictional; not defined in the repository).

## Related Documents

- [database-maintenance.md](../05-database/database-maintenance.md) — Database maintenance.
- [docker-and-postgresql.md](./docker-and-postgresql.md) — Docker/PostgreSQL.
- [production-operations.md](./production-operations.md) — Production operations (proposed).
- [database-troubleshooting.md](../10-operations/database-troubleshooting.md) — Troubleshooting.

## Source Paths

None — backup tooling is not in the repository.

---
*End of document. Classification: DEVOPS — backup and recovery (proposed).*