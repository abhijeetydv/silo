# Engineering Runbook

<!-- role: INTERN -->
## Local Development Setup
1. Start the local PostgreSQL + pgvector container with `docker compose up -d`.
2. Run the backend using `./mvnw spring-boot:run` inside `silo-backend/`.
3. Start the Vite frontend using `npm run dev` inside `silo-frontend/`.

<!-- role: BACKEND -->
## Staging API & Debugging
- Staging base URL: `https://api.staging.internal.silo.dev`.
- To inspect backend logs in staging, run `kubectl logs -n staging deploy/silo-backend --tail=200`.
- All internal service-to-service calls require the `X-Internal-Trace-Id` header.

<!-- role: ADMIN -->
## Production Database Reset
- Only on-call admins may run production database resets during an approved maintenance window.
- Always take a fresh snapshot (`pg_dump -Fc silo_prod > backup.dump`) before running destructive migrations.
- Production vault key rotation is performed via `vault operator rekey -init -key-shares=5`.
