---
title: "Backend Configuration"
document_id: "NERO-03-011"
access_role: "BACKEND"
tenant_id: "nero"
---

# Backend Configuration

## Purpose and Audience

This document catalogs the Silo backend configuration: property keys, defaults, environment variables, and how `.env` is loaded.

**Audience:** Backend and DevOps engineers configuring or deploying Silo.

**Access role:** BACKEND. Backend configuration.

## Configuration Sources

`application.properties` uses `spring.config.import=optional:file:.env[.properties],optional:file:../.env[.properties]`, so a `.env` file at the repository root (or the current working directory) provides secrets and database credentials. Values in `.env` take the form `KEY=value` and are exposed as Spring properties.

All other properties use `${ENV_VAR:default}` placeholder resolution, so environment variables override defaults.

## Property Reference

| Property | Source env var | Default | Description |
|---|---|---|---|
| `spring.application.name` | — | `silo-backend` | Application name |
| `server.port` | — | `8080` | HTTP port |
| `spring.datasource.url` | `SPRING_DATASOURCE_URL` | (required) | JDBC URL |
| `spring.datasource.username` | `SPRING_DATASOURCE_USERNAME` | (required) | DB username |
| `spring.datasource.password` | `SPRING_DATASOURCE_PASSWORD` | (required) | DB password |
| `spring.datasource.driver-class-name` | — | `org.postgresql.Driver` | JDBC driver |
| `spring.jpa.hibernate.ddl-auto` | — | `validate` | Schema validation (no auto-create) |
| `spring.jpa.show-sql` | — | `true` | Log SQL |
| `spring.jpa.properties.hibernate.dialect` | — | `PostgreSQLDialect` | Dialect |
| `spring.flyway.enabled` | — | `true` | Enable Flyway |
| `spring.flyway.baseline-on-migrate` | — | `true` | Baseline existing schema |
| `spring.flyway.baseline-version` | — | `1` | Baseline version |
| `spring.flyway.clean-disabled` | — | `true` | Disable `flyway clean` |
| `app.jwt.secret` | `JWT_SECRET` | (required) | HS256 signing key |
| `app.jwt.expiration-ms` | `JWT_EXPIRATION_MS` | `86400000` | JWT lifetime (24h) |
| `spring.ai.openai.base-url` | `GEMINI_BASE_URL` | `https://generativelanguage.googleapis.com/v1beta/openai` | Gemini OpenAI-compatible endpoint |
| `spring.ai.openai.chat.completions-path` | — | `/chat/completions` | Chat path |
| `spring.ai.openai.embedding.embeddings-path` | — | `/embeddings` | Embeddings path |
| `spring.ai.openai.api-key` | `GEMINI_API_KEY` | (required) | Gemini API key |
| `spring.ai.openai.chat.options.model` | `GEMINI_CHAT_MODEL` | `gemini-2.5-flash` | Chat model |
| `spring.ai.openai.embedding.options.model` | `GEMINI_EMBEDDING_MODEL` | `gemini-embedding-001` | Embedding model |
| `spring.ai.openai.embedding.options.dimensions` | `VECTOR_DIMENSIONS` | `768` | Embedding dimensions |
| `spring.ai.vectorstore.pgvector.initialize-schema` | — | `false` | Schema managed by Flyway |
| `spring.ai.vectorstore.pgvector.index-type` | — | `HNSW` | Vector index type |
| `spring.ai.vectorstore.pgvector.distance-type` | — | `COSINE_DISTANCE` | Distance metric |
| `spring.ai.vectorstore.pgvector.dimensions` | `VECTOR_DIMENSIONS` | `768` | Vector store dimensions |
| `silo.rag.similarity-threshold` | — | `0.50` | Min retrieval similarity |
| `silo.rag.top-k` | — | `8` | Max chunks retrieved |

### Required `.env` Variables

| Variable | Purpose | Example |
|---|---|---|
| `SPRING_DATASOURCE_URL` | JDBC URL | `jdbc:postgresql://localhost:5432/silo_db` |
| `SPRING_DATASOURCE_USERNAME` | DB user | `<db_user>` |
| `SPRING_DATASOURCE_PASSWORD` | DB password | `<db_password>` |
| `JWT_SECRET` | HS256 signing key | ≥32 bytes |
| `GEMINI_API_KEY` | Gemini API key | API key |

## Test Profile Configuration

`src/test/resources/application-test.properties`:

| Property | Value |
|---|---|
| `spring.datasource.url` | `${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}` |
| `spring.datasource.username` | `${SPRING_DATASOURCE_USERNAME}` |
| `spring.datasource.password` | `${SPRING_DATASOURCE_PASSWORD}` |
| `spring.jpa.hibernate.ddl-auto` | `validate` |
| `spring.ai.vectorstore.pgvector.initialize-schema` | `false` |
| `spring.flyway.clean-disabled` | `true` |

The test profile is guarded by `TestProfileDatabaseGuard`, which aborts if the resolved database is `silo_db`.

## CORS Configuration

`SecurityConfig.corsConfigurationSource`:
- Allowed origins: `http://localhost:5173` (frontend dev server).
- Allowed methods: GET, POST, PUT, PATCH, DELETE, OPTIONS.
- Allowed headers: Authorization, Content-Type.
- Allow credentials: true.

## Feature Flags / Conditional Beans

- `NexoraRechunkMaintenanceRunner`: `@ConditionalOnProperty(name = "silo.maintenance.rechunk.enabled", havingValue = "true")`. Defaults to dry-run (`silo.maintenance.rechunk.dry-run=true`). Corpus dir defaults to `../samples/nexora-company-docs`.

## Configuration-Related Security Notes

- `JWT_SECRET` is a required secret; there is no default. A weak or reused secret compromises all JWTs.
- `GEMINI_API_KEY` is required for LLM and embedding calls; without them, chat and ingestion fail.
- `spring.jpa.show-sql=true` logs SQL including parameter values; consider disabling in production to avoid logging sensitive data.

## Related Documents

- [backend-development-guide.md](./backend-development-guide.md) — Build and run procedures.
- [docker-and-postgresql.md](../07-infrastructure/docker-and-postgresql.md) — Local database.
- [environment-configuration.md](../07-infrastructure/environment-configuration.md) — Infrastructure environment config.
- `silo-backend/src/main/resources/application.properties` — Actual config file.

## Source Paths

- `silo-backend/src/main/resources/application.properties`
- `silo-backend/src/test/resources/application-test.properties`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`
- `.env` (repository root, gitignored)

---
*End of document. Classification: BACKEND — backend configuration.*