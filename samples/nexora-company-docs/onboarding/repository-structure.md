---
document_id: DOC-008
title: Repository Structure
version: 1.1
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: onboarding
status: active
---

# Repository Structure

## Monorepo Layout

Nexora Cloud source code is maintained in a single Git repository, `github.com/nexora-technologies/nexora-cloud`, using a modular monorepo layout. Each microservice is a separate Maven module, and shared libraries are versioned together.

```
nexora-cloud/
├── .github/
│   └── workflows/
│       ├── ci.yml
│       ├── cd.yml
│       └── security-scan.yml
├── docker/
│   └── compose.yaml
├── docs/                          (this knowledge base, mirrored)
│   └── nexora-company-docs/
├── lib/
│   ├── nexora-common/             # Shared exceptions, DTOs, utilities
│   ├── nexora-security/           # JWT, RBAC, tenant context utilities
│   └── nexora-observability/      # OpenTelemetry, logging, metrics auto-config
├── services/
│   ├── api-gateway/
│   │   ├── pom.xml
│   │   └── src/
│   ├── auth-service/
│   ├── user-service/
│   ├── order-service/
│   ├── payment-service/
│   ├── subscription-service/
│   ├── notification-service/
│   └── analytics-service/
├── frontend/
│   ├── package.json
│   ├── vite.config.ts
│   └── src/
├── pom.xml                        # Parent POM
├── mvnw
└── README.md
```

## Module Details

### Parent POM (`pom.xml`)

Defines dependency management, Java 21 compiler settings, Spring Boot 3.4.x version, and common plugins (checkstyle, spotbugs, jacoco). All service modules inherit from this parent.

### `lib/nexora-common`

Shared Java library containing:
- Base exception classes (`NexoraException`, `TenantIsolationException`)
- Standard error response DTO (`ApiErrorResponse`)
- Pagination DTO (`PageResponse`)
- Audit entity base class (`AuditableEntity`)

### `lib/nexora-security`

Shared security library containing:
- JWT token utilities (`JwtTokenProvider`)
- Tenant context holder (`TenantContext`)
- RBAC annotations (`@RequiresTenant`, `@RequiresRole`)
- Spring Security filter configuration

### `lib/nexora-observability`

Shared observability auto-configuration:
- OpenTelemetry tracer and propagator setup
- Structured JSON log formatter
- Prometheus metrics registry configuration

## Service Module Structure

Each service under `services/` follows the same internal layout:

```
services/<service-name>/
├── pom.xml
├── src/
│   ├── main/
│   │   ├── java/com/nexora/<service>/
│   │   │   ├── controller/        # REST controllers
│   │   │   ├── service/           # Business logic
│   │   │   ├── repository/        # Spring Data JPA repositories
│   │   │   ├── entity/            # JPA entities
│   │   │   ├── dto/               # Request/response DTOs
│   │   │   ├── mapper/            # Entity-DTO mappers
│   │   │   ├── config/            # Spring configuration
│   │   │   ├── security/          # Security config
│   │   │   ├── kafka/             # Kafka producers/consumers
│   │   │   └── exception/         # Service-specific exceptions
│   │   └── resources/
│   │       ├── application.yml
│   │       ├── application-local.yml
│   │       └── db/migration/      # Flyway SQL migrations
│   └── test/
│       ├── java/                  # Unit and integration tests
│       └── resources/
│           └── application-test.yml
```

## Frontend Structure

```
frontend/
├── src/
│   ├── components/                # Shared React components
│   ├── pages/                     # Route-level page components
│   ├── services/                  # API client services (axios/fetch)
│   ├── hooks/                     # Custom React hooks
│   ├── types/                     # TypeScript type definitions
│   ├── utils/                     # Utility functions
│   └── main.tsx                   # Application entry point
├── vite.config.ts
├── tsconfig.json
└── package.json
```

## Configuration Files

| File | Purpose |
|------|---------|
| `pom.xml` | Parent Maven POM |
| `services/*/pom.xml` | Service-specific Maven POM |
| `services/*/src/main/resources/application.yml` | Base Spring Boot configuration |
| `services/*/src/main/resources/application-local.yml` | Local development overrides |
| `services/*/src/main/resources/db/migration/V*.sql` | Flyway migrations |
| `.github/workflows/ci.yml` | Continuous integration pipeline |
| `.github/workflows/cd.yml` | Continuous deployment pipeline |
| `docker/compose.yaml` | Local Docker Compose stack |

## Documentation Repository

This knowledge base (`nexora-company-docs/`) is maintained as a parallel documentation effort. It is not generated from code comments; engineers must manually update it when APIs, schemas, or procedures change (see `company/engineering-processes.md`).

## Related Documents

- `onboarding/getting-started.md` — Getting started guide
- `onboarding/local-development.md` — Local development environment
- `onboarding/coding-guidelines.md` — Coding guidelines
- `onboarding/pull-request-guidelines.md` — Pull request guidelines
- `company/knowledge-index.md` — Cross-reference index

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Platform Engineering | Initial repository structure |
| 1.1 | 2026-12-24 | Platform Engineering | Added frontend structure and config file table |