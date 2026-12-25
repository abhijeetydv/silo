---
document_id: DOC-013
title: Service Dependencies and Communication Matrix
version: 1.2
last_updated: 2026-12-24
owner: Backend Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: architecture
status: active
---

# Service Dependencies and Communication Matrix

## Purpose

Define which Nexora Cloud services communicate with each other, the protocol used (REST or Kafka), the direction of the dependency, and the failure behavior when a dependency is unavailable. This document ensures every service dependency is documented and consistent across architecture, API, and troubleshooting documents.

## Dependency Notation

- `→` : Service A depends on Service B (A calls B).
- `REST` : Synchronous HTTP call.
- `Kafka (pub)` : Service publishes to a Kafka topic.
- `Kafka (sub)` : Service consumes from a Kafka topic.
- `DB` : Service owns a PostgreSQL schema.
- `Redis` : Service uses Redis for caching.

## Service Dependency Matrix

| Service | Depends On | Protocol | Direction | Purpose | Failure Behavior |
|---------|-----------|----------|-----------|---------|------------------|
| API Gateway | Authentication Service | REST | Gateway → Auth | Validate JWT tokens | Return 401 for all requests |
| API Gateway | All backend services | REST | Gateway → Service | Route requests | Return 502/503 for unavailable service |
| Authentication Service | PostgreSQL (auth_schema) | DB | Auth → DB | Store users, refresh tokens | Service unavailable |
| Authentication Service | Redis | Cache | Auth → Cache | Cache validated tokens | Degraded performance (more DB hits) |
| User Service | PostgreSQL (user_schema) | DB | User → DB | Store tenants, profiles, memberships | Service unavailable |
| User Service | Redis | Cache | User → Cache | Cache profiles, tenant config | Degraded performance |
| User Service | Kafka | Kafka (pub) | User → Notification | Publish `user.invited` | Event queued; notification delayed |
| Order Service | PostgreSQL (order_schema) | DB | Order → DB | Store orders, order items | Service unavailable |
| Order Service | Redis | Cache | Order → Cache | Cache orders | Degraded performance |
| Order Service | Payment Service | REST | Order → Payment | Initiate payment for order | Order stays `PENDING`; 502 to client |
| Order Service | Kafka | Kafka (pub/sub) | Order ↔ Kafka | Produce order events; consume payment events | Event processing paused |
| Payment Service | PostgreSQL (payment_schema) | DB | Payment → DB | Store payments, refunds | Service unavailable |
| Payment Service | Redis | Cache | Payment → Cache | Cache payments, idempotency keys | Degraded performance |
| Payment Service | External Payment Provider | REST | Payment → Provider | Process card payments | Payment fails; retry with backoff |
| Payment Service | Kafka | Kafka (pub/sub) | Payment ↔ Kafka | Produce payment events; consume order.created | Event processing paused |
| Subscription Service | PostgreSQL (subscription_schema) | DB | Subscription → DB | Store subscriptions, plans | Service unavailable |
| Subscription Service | Redis | Cache | Subscription → Cache | Cache subscriptions | Degraded performance |
| Subscription Service | Kafka | Kafka (sub) | Subscription ← Kafka | Consume `payment.completed`/`failed` | Subscription state not updated |
| Notification Service | Kafka | Kafka (sub) | Notification ← Kafka | Consume all notification-triggering events | Notifications delayed |
| Notification Service | Email Provider | REST | Notification → Provider | Send emails | Emails queued; retry |
| Analytics Service | Kafka | Kafka (sub) | Analytics ← Kafka | Consume events for dashboards | Dashboards stale |
| Analytics Service | PostgreSQL (analytics_schema) | DB | Analytics → DB | Store aggregated metrics | Service unavailable |

## Communication Flow: Key Scenarios

### Scenario 1: Create Order (Synchronous REST + Asynchronous Kafka)

```
Client → API Gateway → Order Service (REST)
Order Service → PostgreSQL order_schema (DB write)
Order Service → Kafka topic `order.created` (Kafka pub)
Payment Service ← Kafka topic `order.created` (Kafka sub)
Payment Service → External Payment Provider (REST)
Payment Service → Kafka topic `payment.initiated` (Kafka pub)
Order Service ← Kafka topic `payment.initiated` (Kafka sub)
Order Service → PostgreSQL order_schema (DB update: status PROCESSING)
```

### Scenario 2: User Invitation (REST + Kafka)

```
Client → API Gateway → User Service (REST)
User Service → PostgreSQL user_schema (DB write)
User Service → Kafka topic `user.invited` (Kafka pub)
Notification Service ← Kafka topic `user.invited` (Kafka sub)
Notification Service → Email Provider (REST)
```

### Scenario 3: Subscription Renewal (Kafka-driven)

```
Subscription Service → PostgreSQL subscription_schema (DB: billing cycle)
Subscription Service → Kafka topic `subscription.renewed` (Kafka pub)
Notification Service ← Kafka topic `subscription.renewed` (Kafka sub)
Analytics Service ← Kafka topic `subscription.renewed` (Kafka sub)
```

## Direct Service-to-Service REST Calls

Only the following direct REST calls exist between services (all others use Kafka):

| Caller | Callee | Endpoint | Timeout (example) | Circuit Breaker |
|--------|--------|----------|-------------------|-----------------|
| API Gateway | Authentication Service | `POST /api/v1/auth/validate` | 2s | Yes |
| API Gateway | User Service | `GET /api/v1/users/{id}` | 3s | Yes |
| Order Service | Payment Service | `POST /api/v1/payments` | 5s | Yes |
| Notification Service | Email Provider | `POST https://email-provider.example.com/v1/send` | 10s | Yes |
| Payment Service | External Payment Provider | `POST https://payment-provider.example.com/v1/charge` | 15s | Yes |

All other inter-service communication is asynchronous via Kafka.

## Database Ownership

Each service owns exactly one PostgreSQL schema. Cross-schema foreign keys are prohibited.

| Schema | Owning Service | Tables |
|--------|---------------|--------|
| `auth_schema` | Authentication Service | `users`, `refresh_tokens`, `password_reset_tokens` |
| `user_schema` | User Service | `tenants`, `tenant_memberships`, `user_profiles`, `roles` |
| `order_schema` | Order Service | `orders`, `order_items` |
| `payment_schema` | Payment Service | `payments`, `refunds` |
| `subscription_schema` | Subscription Service | `subscriptions`, `plans`, `billing_cycles` |
| `notification_schema` | Notification Service | `notifications`, `notification_templates` |
| `analytics_schema` | Analytics Service | `aggregated_metrics`, `tenant_dashboards` |

## Redis Cache Ownership

| Key Prefix | Owning Service | TTL (example) | Purpose |
|------------|---------------|---------------|---------|
| `nexora:auth:*` | Authentication Service | 15 min / 7 days | Token caching |
| `nexora:user:*` | User Service | 300–600s | Profile and tenant config |
| `nexora:order:*` | Order Service | 60–120s | Order details and lists |
| `nexora:payment:*` | Payment Service | 300s / 24h | Payment status, idempotency |
| `nexora:subscription:*` | Subscription Service | 300–600s | Subscription details |

## Kafka Topic Ownership

| Topic | Owning Service (Producer) | Consumers |
|-------|---------------------------|-----------|
| `order.created` | Order Service | Payment, Notification, Analytics |
| `order.confirmed` | Order Service | Notification, Analytics |
| `order.cancelled` | Order Service | Notification, Analytics |
| `payment.initiated` | Payment Service | Order, Notification |
| `payment.completed` | Payment Service | Order, Subscription, Notification |
| `payment.failed` | Payment Service | Order, Subscription, Notification |
| `subscription.created` | Subscription Service | Notification, Analytics |
| `subscription.renewed` | Subscription Service | Notification, Analytics |
| `subscription.cancelled` | Subscription Service | Notification, Analytics |
| `user.invited` | User Service | Notification |
| `notification.send` | Notification Service | (internal tracking) |

## Failure Scenarios and Mitigation

### Authentication Service Unavailable

- **Symptom:** API Gateway cannot validate JWTs.
- **Impact:** All authenticated endpoints return 401/502.
- **Mitigation:** API Gateway caches recently validated tokens in Redis for 15 minutes. After cache expiry, requests fail until Auth Service recovers.

### Payment Service Unavailable During Order Creation

- **Symptom:** Order Service REST call to Payment Service fails.
- **Impact:** Order remains `PENDING`; client receives 502.
- **Mitigation:** Client retries with the same `Idempotency-Key`. Order Service retries payment initiation via circuit breaker.

### Kafka Broker Unavailable

- **Symptom:** Producers cannot publish; consumers cannot consume.
- **Impact:** Event-driven flows stall (notifications, analytics, subscription updates).
- **Mitigation:** Producers buffer locally. Consumers pause and resume on recovery. Alerts fire after 5 minutes of broker unavailability.

### Redis Unavailable

- **Symptom:** Cache misses fall through to PostgreSQL.
- **Impact:** Increased database load; higher latency.
- **Mitigation:** Services degrade gracefully (cache-aside pattern). Alert on Redis memory pressure and connection failures.

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-15 | Backend Engineering | Initial dependency matrix |
| 1.1 | 2026-11-20 | Backend Engineering | Added direct REST calls and failure scenarios |
| 1.2 | 2026-12-24 | Backend Engineering | Added Redis and Kafka ownership tables |

## Related Documents

- `architecture/microservices-architecture.md` — Per-service design
- `architecture/event-driven-architecture.md` — Kafka event definitions
- `troubleshooting/kafka-errors.md` — Kafka troubleshooting
- `troubleshooting/database-errors.md` — Database troubleshooting
- `troubleshooting/redis-errors.md` — Redis troubleshooting