---
title: "Environment Configuration"
document_id: "NERO-07-004"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Environment Configuration

## Purpose and Audience

This document catalogs the environment variables used by Silo: backend, frontend, and database.

**Audience:** DevOps engineers configuring deployments.

**Access role:** DEVOPS. Environment configuration.

## Backend Environment Variables

Provided via `.env` (repository root, gitignored) or the host environment. Loaded by `spring.config.import=optional:file:.env[.properties]`.

### Required

| Variable | Purpose | Example |
|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL | `jdbc:postgresql://localhost:5432/silo_db` |
| `SPRING_DATASOURCE_USERNAME` | DB user | `<db_user>` |
| `SPRING_DATASOURCE_PASSWORD` | DB password | `<db_password>` |
| `JWT_SECRET` | HS256 signing key | ≥32 bytes |
| `GEMINI_API_KEY` | Gemini API key | API key string |

### Optional (with defaults)

| Variable | Default | Purpose |
|---|---|---|
| `JWT_EXPIRATION_MS` | `86400000` (24h) | JWT lifetime |
| `GEMINI_BASE_URL` | `https://generativelanguage.googleapis.com/v1beta/openai` | Gemini endpoint |
| `GEMINI_CHAT_MODEL` | `gemini-2.5-flash` | Chat model |
| `GEMINI_EMBEDDING_MODEL` | `gemini-embedding-001` | Embedding model |
| `VECTOR_DIMENSIONS` | `768` | Embedding/vector dimensions |
| `SPRING_TEST_DATASOURCE_URL` | `jdbc:postgresql://localhost:5432/silo_test_db` | Test database URL |
| `silo.maintenance.rechunk.enabled` | (unset) | Enable re-chunk runner |
| `silo.maintenance.rechunk.dry-run` | `true` | Re-chunk dry run |
| `silo.maintenance.rechunk.corpus-dir` | `../samples/nexora-company-docs` | Re-chunk corpus dir |

## Frontend Environment Variables

| Variable | Default | Purpose |
|---|---|---|
| `VITE_API_URL` | `http://localhost:8080` | Backend base URL |

Read in `silo-frontend/src/api/client.js` via `import.meta.env.VITE_API_URL`.

## Database Environment Variables (Docker Compose)

| Variable | Purpose | Example |
|---|---|---|
| `POSTGRES_DB` | Application database name | `silo_db` |
| `POSTGRES_USER` | Superuser | `<db_user>` |
| `POSTGRES_PASSWORD` | Superuser password | `<db_password>` |

## Property Mapping

Backend `application.properties` references:

| Property | Env var |
|---|---|
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` |
| `app.jwt.secret` | `JWT_SECRET` |
| `app.jwt.expiration-ms` | `JWT_EXPIRATION_MS` |
| `spring.ai.openai.api-key` | `GEMINI_API_KEY` |
| `spring.ai.openai.base-url` | `GEMINI_BASE_URL` |
| `spring.ai.openai.chat.options.model` | `GEMINI_CHAT_MODEL` |
| `spring.ai.openai.embedding.options.model` | `GEMINI_EMBEDDING_MODEL` |
| `spring.ai.openai.embedding.options.dimensions` | `VECTOR_DIMENSIONS` |
| `spring.ai.vectorstore.pgvector.dimensions` | `VECTOR_DIMENSIONS` |

## Security Notes

- `.env` contains secrets and is gitignored; do not commit it.
- `JWT_SECRET` compromise allows forging JWTs; rotate if exposed.
- `GEMINI_API_KEY` compromise allows LLM/embedding misuse; rotate if exposed.
- `spring.jpa.show-sql=true` logs SQL; disable in production to avoid logging sensitive data.

## Related Documents

- [infrastructure-overview.md](./infrastructure-overview.md) — Infrastructure overview.
- [docker-and-postgresql.md](./docker-and-postgresql.md) — Docker/PostgreSQL.
- [backend-configuration.md](../03-backend/backend-configuration.md) — Backend properties.
- [local-development-environment.md](./local-development-environment.md) — Dev setup.

## Source Paths

- `.env` (repository root, gitignored)
- `silo-backend/src/main/resources/application.properties`
- `silo-backend/src/test/resources/application-test.properties`
- `silo-frontend/src/api/client.js`

---
*End of document. Classification: DEVOPS — environment configuration.*