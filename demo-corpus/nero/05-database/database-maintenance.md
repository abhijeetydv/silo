---
title: "Database Maintenance"
document_id: "NERO-05-006"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Database Maintenance

## Purpose and Audience

This document describes database maintenance procedures for Silo: migrations, backups, integrity checks, and the optional re-chunk maintenance runner.

**Audience:** DevOps engineers operating PostgreSQL.

**Access role:** DEVOPS. Database operations.

## Running Migrations

Migrations are applied automatically on application startup via Flyway. To run them explicitly:

```bash
cd silo-backend
./mvnw flyway:migrate
```

Flyway configuration is in `application.properties` (`spring.flyway.*`). `clean-disabled=true` prevents `flyway clean`.

Never edit an applied migration file. New migrations are added as `V<N>__description.sql` with a higher version number.

## Test Database

Tests run against `silo_test_db` (created by `docker/init-dbs.sql`). The `TestProfileDatabaseGuard` aborts any test Spring context whose datasource URL resolves to `silo_db`.

Test datasource URL: `jdbc:postgresql://localhost:5432/silo_test_db` (overridable via `SPRING_TEST_DATASOURCE_URL`).

## Backups

No automated backup is configured in the repository. Recommended manual procedure for PostgreSQL:

```bash
# Schema-only dump
pg_dump -U <db_user> -d silo_db --schema-only > silo_db_schema.sql

# Full dump
pg_dump -U <db_user> -d silo_db > silo_db_full.sql

# Restore
psql -U <db_user> -d silo_db < silo_db_full.sql
```

Backups should include the `vector_store` table (embeddings) and the `role_hierarchy` table (access rules), as these are not easily reconstructed.

## Integrity Checks

- Verify extensions: `SELECT * FROM pg_extension WHERE extname IN ('vector', 'uuid-ossp');`
- Verify HNSW index: `\di vector_store` or `SELECT indexname FROM pg_indexes WHERE tablename = 'vector_store';`
- Verify role hierarchy has no cycles: the application prevents cycles on insert, but a direct SQL check can be done via recursive CTE.
- Verify foreign key integrity: `SELECT conname, conrelid::regclass FROM pg_constraint WHERE contype = 'f';`

## Re-Chunk Maintenance Runner

`NexoraRechunkMaintenanceRunner` is a `@CommandLineRunner` enabled by `silo.maintenance.rechunk.enabled=true`. It re-chunks existing documents with the current `MarkdownRoleSplitter`.

Configuration:
- `silo.maintenance.rechunk.enabled` — enable the runner (default false).
- `silo.maintenance.rechunk.dry-run` — default true; simulates without writing.
- `silo.maintenance.rechunk.corpus-dir` — source Markdown directory (default `../samples/nexora-company-docs`).

Behavior:
- Verifies `spring.datasource.url` targets `silo_db` and `current_database() = 'silo_db'` (safety guard).
- For each `DocumentRecord`, re-parses the source file, verifies the SHA-256 content hash matches, re-splits, and (unless dry-run) replaces vectors transactionally.
- Rate-limit retry on HTTP 429 (`RESOURCE_EXHAUSTED`): up to 4 attempts with 65s backoff.
- Paces documents with 6s delay between them.

Run only during a maintenance window, after backing up the database.

## Monitoring Queries

| Purpose | Query |
|---|---|
| Chunk count per role | `SELECT (metadata->>'role') AS role, count(*) FROM vector_store GROUP BY 1;` |
| Documents per role | `SELECT r.name, count(d.id) FROM documents d JOIN roles r ON d.default_role_id = r.id GROUP BY r.name;` |
| Vector index existence | `SELECT indexname FROM pg_indexes WHERE tablename = 'vector_store';` |
| Active admins | `SELECT count(*) FROM users u JOIN roles r ON u.role_id = r.id WHERE r.is_admin AND u.active;` |
| Database size | `SELECT pg_size_pretty(pg_database_size('silo_db'));` |

## Related Documents

- [database-schema.md](./database-schema.md) — Schema definitions.
- [migration-history.md](./migration-history.md) — Migrations.
- [vector-store-design.md](./vector-store-design.md) — Vector store.
- [data-retention-and-deletion.md](./data-retention-and-deletion.md) — Retention.
- [database-troubleshooting.md](../10-operations/database-troubleshooting.md) — Troubleshooting.
- [docker-and-postgresql.md](../07-infrastructure/docker-and-postgresql.md) — Local database.
- [production-operations.md](../07-infrastructure/production-operations.md) — Production operations.
- [backup-and-recovery.md](../07-infrastructure/backup-and-recovery.md) — Backup procedures.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/maintenance/NexoraRechunkMaintenanceRunner.java`
- `silo-backend/src/main/resources/application.properties`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`
- `docker/init-dbs.sql`

---
*End of document. Classification: DEVOPS — database operations.*