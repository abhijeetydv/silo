---
document_id: DOC-011
title: System Overview — High-Level Architecture
version: 1.2
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: architecture
status: active
---

# System Overview — High-Level Architecture

## Purpose

Provide a high-level view of the Nexora Cloud architecture, including the deployment topology, network boundaries, data flow, and core design principles. This document is the starting point for understanding how the system fits together.

## Deployment Topology

Nexora Cloud is deployed on AWS using Kubernetes (EKS). The architecture separates concerns into distinct network zones:

```
Internet
    |
[Application Load Balancer]  (public, HTTPS 443)
    |
[API Gateway]                (Kubernetes, port 8080)
    |
+----------------+----------------+----------------+
|                |                |              |
[Auth Service] [User Service] [Order Service] [Payment Service]
[Subscription] [Notification] [Analytics]     (each: K8s pod)
    |                |                |              |
+----------------+----------------+----------------+
|                |                |              |
[PostgreSQL RDS] [Redis (ElastiCache)] [Kafka (MSK)]
```

### Network Zones

- **Public zone:** Application Load Balancer (ALB) terminates TLS and forwards traffic to the API Gateway.
- **Private application zone:** Microservice pods run in private subnets; not directly reachable from the internet.
- **Private data zone:** Amazon RDS for PostgreSQL, Amazon ElastiCache for Redis, and Amazon MSK for Kafka run in isolated subnets accessible only from application pods.

### Traffic Flow

1. Client sends HTTPS request to `https://api.nexora.example.com`.
2. ALB terminates TLS, adds `X-Forwarded-For`, forwards to API Gateway.
3. API Gateway validates the JWT, extracts the tenant ID and correlation ID, and routes to the target service.
4. The target service enforces tenant isolation, executes business logic, and may publish Kafka events or call other services via REST.
5. Responses flow back through the same path to the client.

## Core Design Principles

| Principle | Description |
|-----------|-------------|
| Multi-tenancy | Each customer is a tenant. Data is isolated by `tenant_id` at every layer. |
| Service autonomy | Each service owns its database schema; no service accesses another service's database. |
| Observability by default | Structured JSON logs, Prometheus metrics, OpenTelemetry traces with correlation IDs. |
| Resilience | Retries, circuit breakers, bulkheads, and dead-letter queues for Kafka consumers. |
| Idempotency | State-changing operations use client-supplied idempotency keys. |
| Defense in depth | ALB WAF, API Gateway authentication, service-level authorization, database-level tenant isolation. |

## Services and Their Roles

| Service | Role | Communication Pattern |
|---------|------|----------------------|
| API Gateway | Entry point, routing, rate limiting, correlation IDs | REST in/out |
| Authentication Service | JWT issuance, validation, refresh tokens | REST, database |
| User Service | User profiles, org membership, roles | REST, Kafka producer |
| Order Service | Order lifecycle | REST, Kafka producer/consumer |
| Payment Service | Payment processing, refunds | REST, Kafka producer/consumer |
| Subscription Service | Plans, renewals, cancellations | REST, Kafka producer/consumer |
| Notification Service | Email and in-app notifications | Kafka consumer, email provider |
| Analytics Service | Aggregated reporting | Kafka consumer, REST |

## Data Flow Example: Creating an Order

1. Client calls `POST /api/v1/orders` with an `Idempotency-Key` header and JWT.
2. API Gateway validates the JWT and routes to Order Service.
3. Order Service validates tenant isolation, persists the order (status `PENDING`), and publishes `order.created` to Kafka.
4. Payment Service consumes `order.created`, initiates payment, and publishes `payment.initiated`.
5. Order Service consumes `payment.initiated` and updates order status to `PROCESSING`.
6. When payment completes, Payment Service publishes `payment.completed`.
7. Order Service consumes `payment.completed`, sets order status to `COMPLETED`.
8. Notification Service consumes relevant events and sends email/in-app notifications.
9. Analytics Service consumes events to update tenant dashboards.

## Tenant Isolation Enforcement Points

| Layer | Enforcement Mechanism |
|-------|----------------------|
| API Gateway | Extracts `tenantId` from JWT; rejects requests with missing or mismatched tenant claims |
| API Gateway | Rate limits per tenant |
| Service layer | `TenantContext` filter sets tenant ID; all repository queries filtered by `tenantId` |
| Database | Row-level security and `tenant_id` column on all tenant-owned tables; indexes include `tenant_id` |
| Kafka | Event payloads include `tenantId`; consumers filter by tenant |

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-01 | Platform Engineering | Initial system overview |
| 1.1 | 2026-11-15 | Platform Engineering | Added network zones and enforcement points |
| 1.2 | 2026-12-24 | Platform Engineering | Added data flow example and service roles table |

## Related Documents

- `architecture/microservices-architecture.md` — Detailed service design
- `architecture/service-dependencies.md` — Service communication matrix
- `architecture/authentication-architecture.md` — JWT and authentication flow
- `architecture/event-driven-architecture.md` — Kafka topics and events
- `company/knowledge-index.md` — Service and technology inventory