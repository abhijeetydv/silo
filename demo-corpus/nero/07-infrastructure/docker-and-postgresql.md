---
title: "Docker and PostgreSQL"
document_id: "NERO-07-003"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Docker and PostgreSQL

## Purpose and Audience

This document describes the Docker Compose setup for PostgreSQL/pgvector and how the Silo backend connects to it.

**Audience:** DevOps engineers operating the database.

**Access role:** DEVOPS. Docker and PostgreSQL operations.

## Docker Compose (`docker-compose.yml`)

```yaml
services:
  postgres:
    image: pgvector/pgvector:pg16
    container_name: silo-postgres
    environment:
      POSTGRES_DB: ${POSTGRES_DB}
      POSTGRES_USER: ${POSTGRES_USER}
      POSTGRES_PASSWORD: ${POSTGRES_PASSWORD}
    ports:
      - "5432:5432"
    volumes:
      - ./docker/init-dbs.sql:/docker-entrypoint-initdb.d/init-dbs.sql:ro
```

- Image: `pgvector/pgvector:pg16` (PostgreSQL 16 with pgvector extension).
- Container name: `silo-postgres`.
- Port: `5432:5432`.
- Initialization: `docker/init-dbs.sql` is mounted read-only into `/docker-entrypoint-initdb.d/`.

## Database Initialization (`docker/init-dbs.sql`)

```sql
CREATE DATABASE silo_test_db;
```

This creates the test database used by the backend's `test` profile (`silo_test_db`). The application database (`silo_db`) is created via the `POSTGRES_DB` environment variable.

## pgvector Extension

The `vector` extension is created by Flyway migration `V1__baseline.sql`:

```sql
CREATE EXTENSION IF NOT EXISTS vector;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";
```

The `vector_store.embedding` column uses `vector(768)`.

## Backend Connection

The backend connects via JDBC:

- URL: `spring.datasource.url` (`SPRING_DATASOURCE_URL`), e.g. `jdbc:postgresql://localhost:5432/silo_db`.
- Username: `SPRING_DATASOURCE_USERNAME`.
- Password: `SPRING_DATASOURCE_PASSWORD`.
- Driver: `org.postgresql.Driver`.

Connection properties are in `application.properties`; credentials come from `.env`.

## Test Database

Tests use `silo_test_db` (`SPRING_TEST_DATASOURCE_URL`, default `jdbc:postgresql://localhost:5432/silo_test_db`). The `TestProfileDatabaseGuard` aborts any test context whose datasource resolves to `silo_db`.

## Common Operations

| Task | Command |
|---|---|
| Start database | `docker compose up -d` |
| Stop database | `docker compose down` |
| View logs | `docker logs silo-postgres` |
| Connect with psql | `psql -U <db_user> -d silo_db -h localhost -p 5432` |
| Connect to test DB | `psql -U <db_user> -d silo_test_db -h localhost -p 5432` |

## Common Issues

| Issue | Likely cause | Fix |
|---|---|---|
| Container won't start | Port 5432 already in use | Stop the conflicting process or change the host port |
| Backend can't connect | `.env` credentials mismatch | Verify `SPRING_DATASOURCE_*` values |
| `vector` extension missing | Migration V1 not applied | Verify Flyway ran; check `pg_extension` |
| Test DB missing | `init-dbs.sql` not mounted | Verify `docker compose up` recreated the container |

## Related Documents

- [infrastructure-overview.md](./infrastructure-overview.md) — Infrastructure overview.
- [environment-configuration.md](./environment-configuration.md) — Environment variables.
- [database-architecture.md](../02-architecture/database-architecture.md) — Database architecture.
- [database-schema.md](../05-database/database-schema.md) — Schema.
- [local-development-environment.md](./local-development-environment.md) — Dev environment setup.

## Source Paths

- `docker-compose.yml`
- `docker/init-dbs.sql`
- `silo-backend/src/main/resources/application.properties`
- `silo-backend/src/test/resources/application-test.properties`

---
*End of document. Classification: DEVOPS — Docker and PostgreSQL.*