---
title: "Database Troubleshooting"
document_id: "NERO-10-003"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Database Troubleshooting

## Purpose and Audience

This document describes how to troubleshoot PostgreSQL/pgvector issues for Silo.

**Audience:** DevOps engineers.

**Access role:** DEVOPS. Database operations.

## Connection Issues

| Symptom | Likely cause | Action |
|---|---|---|
| `Connection refused` | PostgreSQL not running or wrong port | `docker compose up -d`; check port 5432 |
| `Authentication failed` | Wrong credentials | Verify `SPRING_DATASOURCE_*` in `.env` |
| `database "silo_db" does not exist` | Wrong DB name | Verify `POSTGRES_DB` and `SPRING_DATASOURCE_URL` |

## Extension Issues

| Symptom | Likely cause | Action |
|---|---|---|
| `type "vector" does not exist` | `pgvector` extension not installed | Migration V1 creates it; verify `CREATE EXTENSION vector` |
| `function uuid_generate_v4() does not exist` | `uuid-ossp` not installed | Migration V1 creates it |

## Schema Issues

| Symptom | Likely cause | Action |
|---|---|---|
| Application fails to start with schema validation error | Entity/migration drift | `spring.jpa.hibernate.ddl-auto=validate`; check migrations V1–V5 |
| Missing column (`role_id`, `default_role_id`) | Migration V3 not applied | Run Flyway migrations |

## Safe Queries (Read-Only)

```sql
SELECT 1;
SELECT current_database();
SELECT extname FROM pg_extension WHERE extname IN ('vector','uuid-ossp');
SELECT indexname FROM pg_indexes WHERE tablename = 'vector_store';
SELECT (metadata->>'role') AS role, count(*) FROM vector_store GROUP BY 1;
SELECT count(*) FROM users u JOIN roles r ON u.role_id = r.id WHERE r.is_admin AND u.active;
```

## What Not to Do

- Do not run `DELETE`, `UPDATE`, `TRUNCATE`, or `DROP` as routine troubleshooting.
- Do not run `flyway clean`.
- Do not modify applied migrations.

## Related Documents

- [docker-and-postgresql.md](../07-infrastructure/docker-and-postgresql.md)
- [database-maintenance.md](../05-database/database-maintenance.md)
- [data-retention-and-deletion.md](../05-database/data-retention-and-deletion.md)
- [backup-and-recovery.md](../07-infrastructure/backup-and-recovery.md)

## Source Paths

- `silo-backend/src/main/resources/db/migration/`
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: DEVOPS — database troubleshooting.*