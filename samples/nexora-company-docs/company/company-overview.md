---
document_id: DOC-002
title: Company Overview — Nexora Technologies
version: 1.1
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

# Company Overview — Nexora Technologies

## Identity

**Company name:** Nexora Technologies  
**Industry:** B2B SaaS / Cloud Software  
**Business model:** Multi-tenant SaaS platform  
**Company size:** Approximately 120 employees  
**Engineering department:** Approximately 35 engineers  
**Headquarters:** Fictional — Bengaluru, Karnataka, India (example location for documentation purposes)  
**Product name:** Nexora Cloud

## Product Description

Nexora Cloud is a cloud-based business management platform that allows organizations to:

1. Register and manage their organizations.
2. Invite employees and assign permissions.
3. Manage customer accounts.
4. Create and manage orders.
5. Process payments.
6. Manage recurring subscriptions.
7. Receive email and in-app notifications.
8. Access analytics and operational reports.

The application uses a **multi-tenant architecture**. Each organization is represented by a **tenant**. Data belonging to one tenant must not be accessible to another tenant. Tenant isolation is enforced at the API Gateway, application service layer, and database layer.

## Target Customers

Small and medium-sized businesses that require centralized management of users, orders, subscriptions, billing, and payments. Customers typically have between 10 and 500 employees and operate in retail, professional services, and light manufacturing verticals.

## Engineering Department

The engineering department comprises approximately 35 engineers organized into the following teams:

- **Backend Engineering** (~14 engineers): Owns the Authentication, User, Order, Payment, Subscription, Notification, and Analytics microservices.
- **Frontend Engineering** (~8 engineers): Owns the React/TypeScript web application and its integration with backend APIs.
- **Platform / Infrastructure Engineering** (~6 engineers): Owns Kubernetes clusters, AWS infrastructure, CI/CD pipelines, Docker image builds, and observability tooling.
- **Security Engineering** (~3 engineers): Owns JWT configuration, RBAC policies, secrets management, and security incident response.
- **QA / Test Engineering** (~4 engineers): Owns test automation, integration testing, and quality gates in CI/CD.
- **Database Administration** (~2 engineers, shared with Platform): Owns PostgreSQL schema design, Flyway migrations, connection pooling, and backup/recovery.
- **Engineering Management** (~2 managers): Owns delivery planning, incident escalation, and cross-team coordination.

## Core Engineering Principles

1. **Tenant isolation first:** Every feature must enforce tenant boundaries. Cross-tenant data access is a critical security violation.
2. **Idempotency:** Payment and order operations must be idempotent using client-supplied idempotency keys.
3. **Observability by default:** All services emit structured JSON logs, Prometheus metrics, and OpenTelemetry traces with correlation IDs.
4. **Immutable infrastructure:** Deployments use container images promoted through dev → staging → production via GitHub Actions.
5. **Documentation as code:** Every architectural change is accompanied by an update to this knowledge base.

## Data Residency and Compliance

- Customer data is stored in AWS regions selected per tenant during onboarding.
- Primary region for documentation examples: `ap-south-1` (Mumbai).
- Payment card data is never stored; Nexora integrates with a third-party payment provider using tokenization.

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-11-01 | Engineering Management | Initial company overview |
| 1.1 | 2026-12-24 | Engineering Management | Added engineering team breakdown and data residency notes |

## Related Documents

- `company/engineering-organization.md` — Team responsibilities and service ownership
- `company/engineering-processes.md` — SDLC, code review, and release processes
- `company/knowledge-index.md` — Complete cross-reference index
- `architecture/system-overview.md` — High-level system architecture