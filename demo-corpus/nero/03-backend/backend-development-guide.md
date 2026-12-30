---
title: "Backend Development Guide"
document_id: "NERO-03-001"
access_role: "BACKEND"
tenant_id: "nero"
---

# Backend Development Guide

## Purpose and Audience

This guide explains how to build, run, test, and modify the Silo backend. It is written for backend engineers joining the Silo team.

**Audience:** Backend engineers.

**Access role:** BACKEND. Backend implementation and build procedures.

## Project Layout

```
silo-backend/
├── mvnw                       # Maven wrapper
├── pom.xml                    # Project descriptor
├── HELP.md                    # Project help
├── src/main/java/com/abhijeetydv/silobackend/
│   ├── SiloBackendApplication.java
│   ├── config/AiConfig.java
│   ├── controller/*           # REST controllers
│   ├── dto/*                  # Request/response records
│   ├── model/*                # JPA entities
│   ├── repository/*           # Spring Data JPA repositories
│   ├── security/*             # JWT, filter, security config
│   ├── service/*              # Business services
│   └── maintenance/*          # NexoraRechunkMaintenanceRunner
├── src/main/resources/
│   ├── application.properties
│   └── db/migration/          # Flyway migrations V1–V5
└── src/test/java/...          # Unit and integration tests
```

## Build and Run

### Prerequisites

- Java 21 (Spring Boot 3).
- Maven (wrapper `./mvnw` included).
- PostgreSQL 16 with `pgvector` extension (Docker Compose recommended).

### Local Database

```bash
# From repository root
docker compose up -d
```

This starts `silo-postgres` (pgvector/pgvector:pg16) on port 5432. The `.env` file provides `POSTGRES_DB=silo_db`, `POSTGRES_USER=<db_user>`, `POSTGRES_PASSWORD=<db_password>`. The `docker/init-dbs.sql` script creates `silo_test_db` for tests.

### Backend Configuration

Create or update `.env` at the repository root (loaded via `spring.config.import=optional:file:.env[.properties]`). Required variables:

- `SPRING_DATASOURCE_URL` — e.g., `jdbc:postgresql://localhost:5432/silo_db`
- `SPRING_DATASOURCE_USERNAME`
- `SPRING_DATASOURCE_PASSWORD`
- `JWT_SECRET` — HS256 signing key (at least 32 bytes)
- `GEMINI_API_KEY` — for LLM and embeddings
- Optional: `JWT_EXPIRATION_MS` (default 86400000), `GEMINI_CHAT_MODEL` (default gemini-2.5-flash), `GEMINI_EMBEDDING_MODEL` (default gemini-embedding-001), `VECTOR_DIMENSIONS` (default 768)

### Run

```bash
cd silo-backend
./mvnw spring-boot:run
```

The backend starts on port 8080. `spring.jpa.hibernate.ddl-auto=validate` means startup fails if entity mappings do not match the migrated schema. Flyway runs migrations V1–V5 on startup (`clean-disabled=true`).

## Coding Conventions

- Package: `com.abhijeetydv.silobackend`.
- Controllers: `@RestController`, `@RequestMapping`, `@RequiredArgsConstructor` (Lombok).
- Services: `@Service`, `@RequiredArgsConstructor`, `@Transactional` where writes occur.
- Entities: `@Entity`, Lombok `@Getter/@Setter/@Builder`, `@PrePersist`/`@PreUpdate` for timestamps.
- DTOs: Java `record`s with Jakarta Bean Validation (`@NotBlank`, `@Email`, `@Size`).
- Errors: throw `ResponseStatusException` with the appropriate HTTP status.
- Role names: normalize to uppercase; validate against `^[A-Z][A-Z0-9_]{1,63}$`.

## Adding an Endpoint

1. Add a DTO record in `dto/` if needed.
2. Add a controller method in the relevant controller under `controller/`.
3. Add service logic under `service/`.
4. Add repository queries under `repository/` if needed.
5. Register authorization in `SecurityConfig` if the endpoint requires a specific role.
6. Add tests under `src/test/java/...`.

## Database Changes

Schema changes are made exclusively through Flyway migrations under `src/main/resources/db/migration/`, named `V<N>__description.sql`. Never edit an applied migration. Test migrations against a throwaway database before applying to `silo_db`.

## Testing

- Unit tests: JUnit 5 + Mockito (e.g., `RoleHierarchyServiceTest`, `JwtServiceTest`).
- Integration tests: `@SpringBootTest` with `@ActiveProfiles("test")` against `silo_test_db` (e.g., `PgVectorRoleIsolationIntegrationTest`, `AccountLifecyclePostgreSqlIntegrationTest`).
- The `test` profile is guarded by `TestProfileDatabaseGuard`, which aborts if the datasource URL resolves to `silo_db`.
- Run tests: `./mvnw test`.

## Common Tasks

| Task | Where |
|---|---|
| Add a role | `RoleHierarchyService.createRole` via `POST /api/admin/roles` |
| Add a hierarchy edge | `RoleHierarchyService.addEdge` via `POST /api/admin/roles/edges` |
| Change RAG threshold | `silo.rag.similarity-threshold` in `application.properties` |
| Change embedding model | `GEMINI_EMBEDDING_MODEL` and `VECTOR_DIMENSIONS` |
| Change JWT expiry | `JWT_EXPIRATION_MS` |
| Add a migration | New `V<N>__description.sql` under `db/migration/` |

## Related Documents

- [api-reference.md](./api-reference.md) — Endpoint reference.
- [backend-configuration.md](./backend-configuration.md) — Configuration reference.
- [error-handling.md](./error-handling.md) — Error handling.
- [validation-rules.md](./validation-rules.md) — Validation rules.
- [database-architecture.md](../02-architecture/database-architecture.md) — Schema.
- [migration-history.md](../05-database/migration-history.md) — Migrations.
- [database-migration-workflow.md](../08-engineering-workflows/database-migration-workflow.md) — Migration procedures.
- [testing-strategy.md](../09-testing/testing-strategy.md) — Testing approach.
- [backend-test-architecture.md](../09-testing/backend-test-architecture.md) — Backend test detail.

## Source Paths

- `silo-backend/pom.xml`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/SiloBackendApplication.java`
- `silo-backend/src/main/resources/application.properties`
- `silo-backend/src/main/resources/db/migration/`
- `docker-compose.yml`
- `.env`

---
*End of document. Classification: BACKEND — backend development procedures.*