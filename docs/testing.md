[← Back to Silo README](../README.md)

# Testing

## Backend Tests (`silo-backend`)

### Test Profile and Database Isolation

`silo-backend/src/test/resources/application-test.properties` activates the `test` profile and isolates tests from development and showcase databases:

```properties
spring.datasource.url=${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}
spring.datasource.username=${SPRING_DATASOURCE_USERNAME}
spring.datasource.password=${SPRING_DATASOURCE_PASSWORD}

spring.jpa.hibernate.ddl-auto=validate
spring.ai.vectorstore.pgvector.initialize-schema=false
spring.flyway.url=${SPRING_TEST_DATASOURCE_URL:jdbc:postgresql://localhost:5432/silo_test_db}
spring.flyway.clean-disabled=true
silo.rate-limit.enabled=false
```

- `TestProfileDatabaseGuard` validates `spring.datasource.url` before `ApplicationContext` startup and aborts if the `test` profile points outside a test database.
- `maven-surefire-plugin` in `pom.xml` excludes `SPRING_DATASOURCE_URL` from test processes.

### Running Backend Tests

Ensure PostgreSQL (`docker compose up -d`) is running with `silo_test_db` initialized.

Run standard unit, `WebMvcTest`, security, and integration tests:

```bash
cd silo-backend
./mvnw test
```

Include PostgreSQL showcase immutability and startup cleanup integration tests (`ProtectedShowcasePostgreSqlIntegrationTest`, `ShowcaseCleanupPostgreSqlIntegrationTest`):

```bash
cd silo-backend
./mvnw test -Dsilo.m8.it=true
```

### RAG Evaluation Suites

`RetrievalEvaluationIntegrationTest`, `AnswerEvaluationIntegrationTest`, and `CorpusEvaluationIntegrationTest` exercise retrieval, role isolation, and answer generation against `silo_test_db`. When enabled, they require a reachable PostgreSQL test database and a valid `GEMINI_API_KEY`.

## Frontend Build Verification (`silo-frontend`)

Verify Vite bundling (`dist/`), CSS compilation, and build-time environment variable inlining (`VITE_API_URL`, `VITE_DEMO_PASSWORD`):

```bash
cd silo-frontend
npm run build
```
