<!-- role: INTERN -->
## Local Environment
TOPIC_LOCAL_ENV: Start PostgreSQL and pgvector on port 5432 with docker compose up -d, then run ./mvnw spring-boot:run.

<!-- role: INTERN -->
## Coding Standards
TOPIC_CODING_STANDARDS: Use Java 21 records for DTOs, constructor injection for Spring beans, and SLF4J for structured logging.

<!-- role: BACKEND -->
## Internal Auth Flow
TOPIC_INTERNAL_AUTH: Services validate HS256 JWT tokens with a 15-minute access TTL and propagate X-Internal-Trace-Id across calls.

<!-- role: ADMIN -->
## Vault Key Rotation
TOPIC_VAULT_ROTATION: Rotate production Vault root keys using vault operator rekey -init -key-shares=5 during a maintenance window.
