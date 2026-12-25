---
document_id: DOC-003
title: Engineering Organization — Team Responsibilities and Service Ownership
version: 1.2
last_updated: 2026-12-24
owner: Engineering Management
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: company
status: active
---

# Engineering Organization — Team Responsibilities and Service Ownership

## Engineering Teams

Nexora's engineering department (approximately 35 engineers) is organized into six functional teams. Each team has a defined mission, service ownership, and on-call rotation.

### 1. Backend Engineering

**Size:** 14 engineers  
**Mission:** Build and operate the core microservices that power Nexora Cloud business logic.

**Services owned:**
- Authentication Service (shared ownership with Security Engineering for security policy)
- User Service
- Order Service
- Payment Service
- Subscription Service
- Notification Service
- Analytics Service

**Responsibilities:**
- Design and implement REST APIs following `api/api-conventions.md`.
- Implement tenant isolation in all service operations.
- Own service-to-service communication (REST and Kafka).
- Manage PostgreSQL schemas and Flyway migrations for owned services (with DBA support).
- Configure Redis caching for owned services.
- Write and maintain unit and integration tests.
- Participate in on-call rotation for backend services.

### 2. Frontend Engineering

**Size:** 8 engineers  
**Mission:** Deliver the Nexora Cloud web application and ensure a consistent, accessible user experience.

**Services owned:**
- Nexora Cloud Web Application (React, TypeScript, Vite)

**Responsibilities:**
- Consume backend APIs documented in `api/`.
- Manage frontend state, routing, and form validation.
- Implement role-based UI rendering based on JWT claims.
- Partner with Backend Engineering on API contract changes.
- Own frontend build and deployment via GitHub Actions.

### 3. Platform / Infrastructure Engineering

**Size:** 6 engineers  
**Mission:** Provide reliable, scalable infrastructure and developer tooling.

**Services owned:**
- Kubernetes clusters (dev, staging, production)
- AWS accounts and networking (VPC, ALB, S3, RDS, CloudWatch)
- Docker image builds and container registry
- CI/CD pipelines (GitHub Actions)
- Observability stack (Prometheus, Grafana, OpenTelemetry, CloudWatch)
- API Gateway configuration (routing, rate limiting, correlation IDs)

**Responsibilities:**
- Provision and maintain infrastructure as code.
- Manage deployment pipelines and Helm charts.
- Operate the observability stack and alerting.
- Support database provisioning on Amazon RDS.
- Maintain local development environment (Docker Compose).

### 4. Security Engineering

**Size:** 3 engineers  
**Mission:** Protect customer data, enforce access control, and respond to security incidents.

**Services owned (policy and configuration):**
- Authentication Service security configuration (JWT signing, BCrypt, token lifetimes)
- Secrets management (AWS Secrets Manager integration)
- RBAC policy definitions
- Web Application Firewall (WAF) rules on ALB

**Responsibilities:**
- Define and enforce JWT security policy (see `security/jwt-security.md`).
- Maintain role-based access control policies (see `security/role-based-access-control.md`).
- Rotate secrets and manage encryption keys.
- Lead security incident response.
- Review architecture for security gaps.

### 5. QA / Test Engineering

**Size:** 4 engineers  
**Mission:** Ensure software quality through automated testing and quality gates.

**Services owned:** None (embedded in delivery teams)  
**Responsibilities:**
- Define test strategy (see `testing/testing-strategy.md`).
- Build and maintain integration tests (see `testing/integration-testing.md`).
- Operate quality gates in CI/CD pipelines.
- Coordinate release candidate testing.

### 6. Database Administration

**Size:** 2 engineers (shared with Platform)  
**Mission:** Design, operate, and optimize the PostgreSQL data layer.

**Responsibilities:**
- Review schema designs and Flyway migrations.
- Manage connection pooling (HikariCP) tuning.
- Monitor query performance and index usage.
- Manage backups and point-in-time recovery.
- Assist with deadlock and slow-query troubleshooting (see `troubleshooting/database-errors.md`).

### 7. Engineering Management

**Size:** 2 engineering managers  
**Mission:** Plan delivery, manage escalations, and coordinate cross-team initiatives.

**Responsibilities:**
- Own sprint planning and release calendars.
- Define incident escalation policy (see `incidents/escalation-policy.md`).
- Approve production deployments and rollbacks.
- Maintain this knowledge base.

## Service Ownership Matrix

| Service | Primary Owner | Secondary Owner | On-Call Team |
|---------|---------------|-----------------|--------------|
| API Gateway | Platform / Infrastructure | Backend Engineering | Platform |
| Authentication Service | Security Engineering | Backend Engineering | Backend |
| User Service | Backend Engineering | — | Backend |
| Order Service | Backend Engineering | — | Backend |
| Payment Service | Backend Engineering | Security Engineering (PCI scope) | Backend |
| Subscription Service | Backend Engineering | — | Backend |
| Notification Service | Backend Engineering | — | Backend |
| Analytics Service | Backend Engineering | — | Backend |
| Web Application | Frontend Engineering | — | Frontend |
| Kubernetes / AWS | Platform / Infrastructure | — | Platform |
| PostgreSQL / RDS | Database Administration | Platform | Platform |

## Escalation Contacts

For production incidents, contact the on-call engineer for the affected service per `incidents/escalation-policy.md`. Security-related incidents are escalated directly to Security Engineering.

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-15 | Engineering Management | Initial team structure |
| 1.1 | 2026-11-20 | Engineering Management | Added service ownership matrix |
| 1.2 | 2026-12-24 | Engineering Management | Added escalation contacts and DBA team detail |

## Related Documents

- `company/company-overview.md` — Company and product overview
- `company/engineering-processes.md` — SDLC and release processes
- `architecture/service-dependencies.md` — How services communicate
- `incidents/escalation-policy.md` — Incident escalation contacts and tiers