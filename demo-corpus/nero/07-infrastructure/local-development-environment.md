---
title: "Local Development Environment"
document_id: "NERO-07-002"
access_role: "INTERN"
tenant_id: "nero"
---

# Local Development Environment

## Purpose and Audience

This document explains how to set up a local development environment for Silo: database, backend, and frontend. It is written for onboarding engineers and interns.

**Audience:** New hires and interns setting up their machines.

**Access role:** INTERN. Approved introductory runbook.

## Prerequisites

- Java 21 (for the backend).
- Maven (the project includes `mvnw`).
- Node.js and npm (for the frontend).
- Docker and Docker Compose (for PostgreSQL).

## Step 1: Start PostgreSQL

From the repository root:

```bash
docker compose up -d
```

This starts `silo-postgres` (`pgvector/pgvector:pg16`) on port 5432 and runs `docker/init-dbs.sql` (creates `silo_test_db`).

Verify:

```bash
docker ps
# Should show silo-postgres
```

## Step 2: Configure the Backend

Create `.env` at the repository root (or copy from a template) and configure your own local PostgreSQL credentials (`<db_user>` and `<db_password>`), ensuring `POSTGRES_USER`/`POSTGRES_PASSWORD` match `SPRING_DATASOURCE_USERNAME`/`SPRING_DATASOURCE_PASSWORD`. Required variables:

```env
POSTGRES_DB=silo_db
POSTGRES_USER=<db_user>
POSTGRES_PASSWORD=<db_password>

SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/silo_db
SPRING_DATASOURCE_USERNAME=<db_user>
SPRING_DATASOURCE_PASSWORD=<db_password>

JWT_SECRET=<at least 32 bytes>
JWT_EXPIRATION_MS=86400000

GEMINI_API_KEY=<your Gemini API key>
GEMINI_CHAT_MODEL=gemini-2.5-flash
GEMINI_EMBEDDING_MODEL=gemini-embedding-001
VECTOR_DIMENSIONS=768
```

`JWT_SECRET` and `GEMINI_API_KEY` are required; the backend will not function correctly without them. `GEMINI_CHAT_MODEL` defaults to `gemini-2.5-flash` in `application.properties` if omitted, and can be overridden at runtime via `.env` (for example, `GEMINI_CHAT_MODEL=gemini-3.5-flash-lite`) if configured.

## Step 3: Run the Backend

```bash
cd silo-backend
./mvnw spring-boot:run
```

The backend starts on port 8080. Flyway applies migrations V1–V5 on startup. `spring.jpa.hibernate.ddl-auto=validate` ensures the schema matches the entities.

## Step 4: Run the Frontend

```bash
cd silo-frontend
npm install
npm run dev
```

The frontend starts on `http://localhost:5173` and calls the backend at `http://localhost:8080` (via `VITE_API_URL`).

## Verification

1. Open `http://localhost:5173`.
2. Sign in with an existing account (accounts are created by an admin via the admin API; there is no self-registration).
3. If `mustChangePassword` is true, set a new password first.
4. Ask a question in the chat; verify an answer with citations.
5. Upload a Markdown document as an admin; verify it appears in the knowledge base.

## Common Issues

| Issue | Likely cause | Fix |
|---|---|---|
| Backend fails to start | Missing `JWT_SECRET` or DB connection | Check `.env` and PostgreSQL |
| Flyway validation error | Schema drift | Verify migrations applied; don't edit applied migrations |
| Frontend can't reach backend | CORS or wrong `VITE_API_URL` | Backend on 8080; frontend on 5173 |
| Chat returns insufficient context | No authorized documents | Upload documents or check role access |

## Related Documents

- [infrastructure-overview.md](./infrastructure-overview.md) — Infrastructure overview.
- [docker-and-postgresql.md](./docker-and-postgresql.md) — Docker/PostgreSQL detail.
- [environment-configuration.md](./environment-configuration.md) — Environment variables.
- [backend-development-guide.md](../03-backend/backend-development-guide.md) — Backend build.
- [frontend-development-guide.md](../04-frontend/frontend-development-guide.md) — Frontend build.

## Source Paths

- `docker-compose.yml`
- `docker/init-dbs.sql`
- `.env` (repository root, gitignored)
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: INTERN — development environment runbook.*