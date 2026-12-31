[← Back to Silo README](../README.md)

# Local Development Setup

## Prerequisites

- **Java 21** (uses the `./mvnw` Maven wrapper)
- **Node.js & npm** (React 19 + Vite 6)
- **Docker & Docker Compose** (PostgreSQL 16 + `pgvector`)
- **Google Gemini API key** (`gemini-2.5-flash` and `gemini-embedding-001`)

## 1. Clone the Repository

```bash
git clone https://github.com/abhijeetydv/silo.git
cd silo
```

## 2. Configure Root `.env`

Spring Boot automatically imports `.env` or `../.env` (`spring.config.import=optional:file:.env[.properties],optional:file:../.env[.properties]`). Create `.env` in the repository root:

```properties
POSTGRES_DB=silo_db
POSTGRES_USER=silo_user
POSTGRES_PASSWORD=<replace-with-strong-password>

SPRING_DATASOURCE_URL=jdbc:postgresql://localhost:5432/silo_db
SPRING_DATASOURCE_USERNAME=silo_user
SPRING_DATASOURCE_PASSWORD=<replace-with-strong-password>
SPRING_TEST_DATASOURCE_URL=jdbc:postgresql://localhost:5432/silo_test_db

JWT_SECRET=<replace-with-at-least-32-byte-secret>
JWT_EXPIRATION_MS=86400000
GEMINI_API_KEY=<replace-with-gemini-api-key>
GEMINI_CHAT_MODEL=gemini-2.5-flash
GEMINI_EMBEDDING_MODEL=gemini-embedding-001
VECTOR_DIMENSIONS=768

CORS_ALLOWED_ORIGINS=http://localhost:5173
SHOWCASE_CLEANUP_ENABLED=false
```

## 3. Start PostgreSQL + pgvector

```bash
docker compose up -d
```

`docker-compose.yml` starts `silo-postgres` (`pgvector/pgvector:pg16` on port `5432`). On first container initialization, `docker/init-dbs.sql` executes `CREATE DATABASE silo_test_db;` so automated tests remain isolated from `silo_db`.

## 4. Start the Backend

```bash
cd silo-backend
./mvnw spring-boot:run
```

Flyway applies migrations `V1`–`V6` on startup and Hibernate validates the schema (`ddl-auto=validate`). The backend listens on `http://localhost:8080`.

### Optional: Seed the Nero Demonstration Corpus

To populate a fresh local database with the 9 Nero roles, 13 hierarchy edges, 9 accounts, and 102 Markdown documents from `demo-corpus/nero/`:

```bash
cd silo-backend
./mvnw spring-boot:run \
  -Dsilo.showcase.provision.enabled=true \
  -Dsilo.showcase.default-password=<your-demo-password>
```

`ShowcaseProvisioner` skips `FINAL_REPORT.md`, paces uploads to respect embedding API rate limits, and creates resources with `is_immutable = false`.

## 5. Start the Frontend

In Vite `DEV` mode, `silo-frontend/src/api/client.js` defaults `VITE_API_URL` to `http://localhost:8080`. To display a shared demo password on `/login` locally, optionally create `silo-frontend/.env.local`:

```properties
VITE_DEMO_PASSWORD=<your-demo-password>
```

Install dependencies and start the Vite dev server (`http://localhost:5173`):

```bash
cd silo-frontend
npm install
npm run dev
```

## Troubleshooting

| Symptom | Cause | Resolution |
|---|---|---|
| Backend fails on startup with JWT key error | `JWT_SECRET` is missing or shorter than 32 bytes | Set a `>= 32`-byte `JWT_SECRET` in `.env` |
| Database connection refused on port `5432` | `silo-postgres` container is not running or credentials mismatch | Run `docker compose ps` and verify `.env` `POSTGRES_*` values |
| `silo_test_db` missing during test run | Docker volume existed before `docker/init-dbs.sql` was added | Create `silo_test_db` manually in Postgres or recreate the volume |
| Browser CORS errors in local dev | `CORS_ALLOWED_ORIGINS` missing `http://localhost:5173` or contains `*` | Set `CORS_ALLOWED_ORIGINS=http://localhost:5173` in `.env` |
