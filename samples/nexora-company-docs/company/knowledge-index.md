---
document_id: DOC-005
title: Company Knowledge Index — Cross-Reference and Navigation
version: 1.0
last_updated: 2026-12-24
owner: Engineering Management
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: index
status: active
---

# Company Knowledge Index — Cross-Reference and Navigation

This document is the central cross-reference for the Nexora Cloud engineering knowledge base. It is used to maintain consistency across documents and to audit that all references resolve correctly.

## Company Overview

- **Company:** Nexora Technologies
- **Product:** Nexora Cloud
- **Industry:** B2B SaaS / Cloud Software
- **Business model:** Multi-tenant SaaS platform
- **Engineering size:** ~35 engineers across 6 teams
- **Primary documentation tenant:** `nexora`

## Service Inventory

| Service | Short Name | Owner | Primary Database Schema | Port (example) |
|---------|-----------|-------|------------------------|----------------|
| API Gateway | api-gateway | Platform / Infrastructure | None (stateless) | 8080 |
| Authentication Service | auth-service | Security Engineering | `auth_schema` | 8081 |
| User Service | user-service | Backend Engineering | `user_schema` | 8082 |
| Order Service | order-service | Backend Engineering | `order_schema` | 8083 |
| Payment Service | payment-service | Backend Engineering | `payment_schema` | 8084 |
| Subscription Service | subscription-service | Backend Engineering | `subscription_schema` | 8085 |
| Notification Service | notification-service | Backend Engineering | `notification_schema` | 8086 |
| Analytics Service | analytics-service | Backend Engineering | `analytics_schema` | 8087 |

Each service owns its own database schema. No service directly accesses another service's database. Cross-service communication occurs via REST (synchronous) or Kafka (asynchronous).

## Technology Inventory

| Category | Technology | Version | Purpose |
|----------|-----------|---------|---------|
| Language | Java | 21 | Backend service implementation |
| Framework | Spring Boot | 3.4.x | Backend application framework |
| Security | Spring Security | 6.x | Authentication and authorization |
| Data Access | Spring Data JPA / Hibernate | - | ORM and database access |
| Build | Maven | - | Dependency management and builds |
| Validation | Hibernate Validator | - | Bean validation |
| Database | PostgreSQL | 16 | Primary relational database |
| Cache | Redis | 7 | Distributed caching |
| Migrations | Flyway | - | Database schema versioning |
| Messaging | Apache Kafka | 3.x | Event streaming |
| Frontend | React + TypeScript + Vite | - | Web application |
| Container | Docker | - | Containerization |
| Orchestration | Kubernetes | - | Container orchestration |
| Cloud | AWS | - | Cloud provider |
| Object Storage | Amazon S3 | - | File and artifact storage |
| Managed DB | Amazon RDS for PostgreSQL | - | Managed PostgreSQL |
| Load Balancer | Application Load Balancer | - | Traffic distribution |
| Monitoring | Amazon CloudWatch | - | Logs and metrics |
| CI/CD | GitHub Actions | - | Build, test, deploy |
| Logging | Structured JSON logging | - | Application logging |
| Metrics | Prometheus | - | Time-series metrics |
| Dashboards | Grafana | - | Metrics visualization |
| Tracing | OpenTelemetry | - | Distributed tracing |

## API Inventory

All APIs are under base URL `https://api.nexora.example.com/api/v1`.

| Service | API Document | Base Path | Auth Required | Roles |
|---------|-------------|-----------|---------------|-------|
| API Gateway | `api/api-conventions.md` | `/api/v1` | Yes (JWT) | All authenticated |
| Authentication | `api/authentication-api.md` | `/api/v1/auth` | Mixed | Public + authenticated |
| User | `api/user-api.md` | `/api/v1/users` | Yes (JWT) | All authenticated |
| Order | `api/order-api.md` | `/api/v1/orders` | Yes (JWT) | All authenticated |
| Payment | `api/payment-api.md` | `/api/v1/payments` | Yes (JWT) | All authenticated |
| Subscription | `api/subscription-api.md` | `/api/v1/subscriptions` | Yes (JWT) | All authenticated |
| Notification | `api/notification-api.md` | `/api/v1/notifications` | Yes (JWT) | All authenticated |

## Database Inventory

| Service | Schema | Key Tables | Owner |
|---------|--------|------------|-------|
| Authentication | `auth_schema` | `users`, `refresh_tokens`, `password_reset_tokens` | Security Engineering |
| User | `user_schema` | `tenants`, `tenant_memberships`, `user_profiles`, `roles` | Backend Engineering |
| Order | `order_schema` | `orders`, `order_items` | Backend Engineering |
| Payment | `payment_schema` | `payments`, `refunds` | Backend Engineering |
| Subscription | `subscription_schema` | `subscriptions`, `plans`, `billing_cycles` | Backend Engineering |
| Notification | `notification_schema` | `notifications`, `notification_templates` | Backend Engineering |
| Analytics | `analytics_schema` | `aggregated_metrics`, `tenant_dashboards` | Backend Engineering |

All tenant-owned tables include a `tenant_id` column to enforce tenant isolation.

## Kafka Topic Inventory

| Topic | Producer | Consumer(s) | Event Type |
|-------|----------|-------------|------------|
| `order.created` | Order Service | Payment Service, Notification Service, Analytics Service | OrderCreatedEvent |
| `order.confirmed` | Order Service | Notification Service, Analytics Service | OrderConfirmedEvent |
| `order.cancelled` | Order Service | Notification Service, Analytics Service | OrderCancelledEvent |
| `payment.initiated` | Payment Service | Order Service, Notification Service | PaymentInitiatedEvent |
| `payment.completed` | Payment Service | Order Service, Subscription Service, Notification Service | PaymentCompletedEvent |
| `payment.failed` | Payment Service | Order Service, Notification Service | PaymentFailedEvent |
| `subscription.created` | Subscription Service | Notification Service, Analytics Service | SubscriptionCreatedEvent |
| `subscription.renewed` | Subscription Service | Notification Service, Analytics Service | SubscriptionRenewedEvent |
| `subscription.cancelled` | Subscription Service | Notification Service, Analytics Service | SubscriptionCancelledEvent |
| `user.invited` | User Service | Notification Service | UserInvitedEvent |
| `notification.send` | Multiple services | Notification Service | NotificationSendEvent |

All Kafka events include a `correlationId` and `tenantId` header for tracing and tenant isolation.

## Document Inventory

| ID | Path | Title | Classification | Allowed Roles |
|----|------|-------|----------------|---------------|
| DOC-001 | README.md | Nexora Technologies Engineering Knowledge Base | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-002 | company/company-overview.md | Company Overview — Nexora Technologies | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-003 | company/engineering-organization.md | Engineering Organization | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-004 | company/engineering-processes.md | Engineering Processes | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-005 | company/knowledge-index.md | Company Knowledge Index | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-006 | onboarding/getting-started.md | Getting Started with Nexora Cloud | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-007 | onboarding/local-development.md | Local Development Environment | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-008 | onboarding/repository-structure.md | Repository Structure | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-009 | onboarding/coding-guidelines.md | Coding Guidelines | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-010 | onboarding/pull-request-guidelines.md | Pull Request Guidelines | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-011 | architecture/system-overview.md | System Overview | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-012 | architecture/microservices-architecture.md | Microservices Architecture | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-013 | architecture/service-dependencies.md | Service Dependencies | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-014 | architecture/authentication-architecture.md | Authentication Architecture | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-015 | architecture/event-driven-architecture.md | Event-Driven Architecture | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-016 | api/api-conventions.md | API Conventions | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-017 | api/authentication-api.md | Authentication API | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-018 | api/user-api.md | User API | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-019 | api/order-api.md | Order API | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-020 | api/payment-api.md | Payment API | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-021 | api/subscription-api.md | Subscription API | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-022 | api/notification-api.md | Notification API | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-023 | database/database-architecture.md | Database Architecture | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-024 | database/database-schema.md | Database Schema | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-025 | database/migration-guidelines.md | Migration Guidelines | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-026 | security/security-overview.md | Security Overview | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-027 | security/jwt-security.md | JWT Security | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-028 | security/role-based-access-control.md | Role-Based Access Control | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-029 | security/secrets-management.md | Secrets Management | RESTRICTED | BACKEND, ADMIN |
| DOC-030 | troubleshooting/authentication-errors.md | Authentication Errors | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-031 | troubleshooting/database-errors.md | Database Errors | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-032 | troubleshooting/redis-errors.md | Redis Errors | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-033 | troubleshooting/kafka-errors.md | Kafka Errors | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-034 | devops/development-environment.md | Development Environment | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-035 | devops/ci-cd-pipeline.md | CI/CD Pipeline | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-036 | devops/deployment-procedures.md | Deployment Procedures | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-037 | devops/rollback-procedures.md | Rollback Procedures | CONFIDENTIAL | BACKEND, ADMIN |
| DOC-038 | incidents/incident-response.md | Incident Response | RESTRICTED | ADMIN |
| DOC-039 | incidents/production-runbook.md | Production Runbook | RESTRICTED | ADMIN |
| DOC-040 | incidents/escalation-policy.md | Escalation Policy | RESTRICTED | ADMIN |
| DOC-041 | testing/testing-strategy.md | Testing Strategy | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-042 | testing/integration-testing.md | Integration Testing | INTERNAL | INTERN, BACKEND, ADMIN |
| DOC-043 | evaluation/evaluation-dataset.md | Evaluation Dataset | RESTRICTED | ADMIN |
| DOC-044 | evaluation/expected-access-control-results.md | Expected Access-Control Results | RESTRICTED | ADMIN |
| DOC-045 | quality-report.md | Quality Report | INTERNAL | INTERN, BACKEND, ADMIN |

## Role Permissions Overview

| Role | Access Level | Can Read | Cannot Read |
|------|-------------|----------|-------------|
| INTERN | Basic | All INTERNAL documents | CONFIDENTIAL, RESTRICTED documents |
| BACKEND | Intermediate | INTERNAL + CONFIDENTIAL documents | RESTRICTED documents |
| ADMIN | Full | All documents | None (secrets still excluded) |

## Important Terminology

- **Tenant:** An organization registered in Nexora Cloud; the boundary for data isolation.
- **Tenant ID:** A UUID identifying a tenant; included in JWT claims and on all tenant-owned tables.
- **Correlation ID:** A unique identifier propagated through all service calls for request tracing.
- **Idempotency Key:** A client-supplied key ensuring a state-changing operation executes at most once.
- **Access Token:** A short-lived JWT (15 minutes) signed with an asymmetric key (RS256).
- **Refresh Token:** A long-lived token (7 days) stored in PostgreSQL, used to obtain new access tokens.
- **Event:** A Kafka message representing a business occurrence (e.g., `order.created`).
- **Dead Letter Queue (DLQ):** A Kafka topic storing messages that failed processing after retries.

## Glossary

| Term | Definition |
|------|------------|
| API Gateway | Single public entry point handling routing, authentication token propagation, rate limiting, and correlation IDs. |
| BCrypt | Adaptive password hashing function used for user passwords. |
| Flyway | Database migration tool versioning schema changes. |
| HikariCP | Connection pooling library used by Spring Boot for PostgreSQL connections. |
| Idempotency | Property ensuring repeated identical requests produce the same result without side effects. |
| JWT | JSON Web Token; stateless access token signed with RS256, expiring after 15 minutes. |
| Multi-tenancy | Architecture where a single instance serves multiple tenants with isolated data. |
| RS256 | RSA Signature with SHA-256; asymmetric JWT signing algorithm. |
| Tenant Isolation | Security guarantee that one tenant cannot access another tenant's data. |

## Cross-Document Navigation

Start here based on your goal:

- **New engineer onboarding:** `onboarding/getting-started.md` → `onboarding/local-development.md` → `architecture/system-overview.md`
- **Understand service communication:** `architecture/microservices-architecture.md` → `architecture/service-dependencies.md` → `architecture/event-driven-architecture.md`
- **Implement an API:** `api/api-conventions.md` → relevant service API doc → `database/database-schema.md`
- **Troubleshoot production:** `troubleshooting/<domain>-errors.md` → `incidents/production-runbook.md` → `incidents/escalation-policy.md`
- **Deploy a service:** `devops/ci-cd-pipeline.md` → `devops/deployment-procedures.md` → `devops/rollback-procedures.md`
- **Security questions:** `security/security-overview.md` → `security/jwt-security.md` → `security/role-based-access-control.md`

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-12-24 | Engineering Management | Initial knowledge index |