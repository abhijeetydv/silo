---
document_id: DOC-012
title: Microservices Architecture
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

# Microservices Architecture

## Purpose

Describe the internal design of each Nexora Cloud microservice, including its responsibilities, API surface, data ownership, Kafka participation, and dependencies. This document complements `architecture/system-overview.md` and `architecture/service-dependencies.md`.

## Service Design Template

Each microservice follows a consistent internal structure:

- **Hexagonal architecture:** Controllers (inbound adapters), services (domain logic), repositories (outbound adapters), Kafka consumers/producers (outbound/inbound adapters).
- **Database per service:** Each service owns a dedicated PostgreSQL schema. No cross-schema joins or foreign keys across services.
- **Stateless services:** All session state is in JWTs or Redis; service instances are interchangeable.
- **Caching:** Read-heavy data is cached in Redis with tenant-scoped keys and short TTLs.
- **Observability:** OpenTelemetry instrumentation, structured JSON logging, Prometheus metrics.

## Service-by-Service Design

### 1. API Gateway (`api-gateway`)

**Owner:** Platform / Infrastructure Engineering  
**Port:** 8080  
**Database:** None

**Responsibilities:**
- Single public entry point for all client traffic.
- Routes requests to backend services based on path prefix.
- Propagates JWT tokens and correlation IDs downstream.
- Enforces rate limiting per tenant and per API key.
- Performs basic request validation (content type, required headers).
- Terminates TLS at the ALB; internal traffic is HTTP within the cluster.

**Routes:**

| Path Prefix | Target Service |
|-------------|---------------|
| `/api/v1/auth` | Authentication Service |
| `/api/v1/users` | User Service |
| `/api/v1/orders` | Order Service |
| `/api/v1/payments` | Payment Service |
| `/api/v1/subscriptions` | Subscription Service |
| `/api/v1/notifications` | Notification Service |
| `/api/v1/analytics` | Analytics Service |

**Rate Limits (example):**
- Auth endpoints: 10 requests/minute per IP.
- Other endpoints: 100 requests/minute per tenant.

### 2. Authentication Service (`auth-service`)

**Owner:** Security Engineering (primary), Backend Engineering (secondary)  
**Port:** 8081  
**Database:** `auth_schema` — tables: `users`, `refresh_tokens`, `password_reset_tokens`

**Responsibilities:**
- User registration and login.
- JWT access token issuance (15-minute expiry, RS256 signed).
- Refresh token management (7-day expiry, stored in PostgreSQL).
- Password hashing with BCrypt.
- Token validation and revocation.
- Password reset with time-limited tokens.

**Cache usage (Redis):**
- Key: `nexora:auth:token:<tokenHash>` — TTL 15 minutes — caches validated access tokens to reduce database lookups.
- Key: `nexora:auth:refresh:<tokenHash>` — TTL 7 days — tracks active refresh tokens.

### 3. User Service (`user-service`)

**Owner:** Backend Engineering  
**Port:** 8082  
**Database:** `user_schema` — tables: `tenants`, `tenant_memberships`, `user_profiles`, `roles`

**Responsibilities:**
- User profile management.
- Organization (tenant) creation and management.
- User invitations and membership.
- User status (active, suspended, invited, deactivated).
- Role assignments within a tenant.

**Cache usage (Redis):**
- Key: `nexora:user:profile:<userId>` — TTL 300 seconds — caches user profile.
- Key: `nexora:tenant:config:<tenantId>` — TTL 600 seconds — caches tenant configuration.
- Key: `nexora:user:memberships:<userId>` — TTL 300 seconds — caches tenant memberships for a user.

**Kafka:** Publishes `user.invited` when a user is invited.

### 4. Order Service (`order-service`)

**Owner:** Backend Engineering  
**Port:** 8083  
**Database:** `order_schema` — tables: `orders`, `order_items`

**Responsibilities:**
- Order creation, updates, lifecycle transitions, cancellation.
- Order history and querying.
- Order statuses: `PENDING`, `CONFIRMED`, `PROCESSING`, `COMPLETED`, `CANCELLED`, `FAILED`.

**Cache usage (Redis):**
- Key: `nexora:order:<orderId>` — TTL 120 seconds — caches recent order details.
- Key: `nexora:tenant:orders:<tenantId>` — TTL 60 seconds — caches order list per tenant.

**Kafka:**
- Produces: `order.created`, `order.confirmed`, `order.cancelled`.
- Consumes: `payment.initiated`, `payment.completed`, `payment.failed`.

### 5. Payment Service (`payment-service`)

**Owner:** Backend Engineering  
**Port:** 8084  
**Database:** `payment_schema` — tables: `payments`, `refunds`

**Responsibilities:**
- Payment initiation with idempotency keys.
- Payment status tracking.
- Integration with third-party payment provider (tokenized; no raw card data stored).
- Refund requests and processing.
- Payment reconciliation.

**Security:** PCI scope. Raw card numbers (PAN) and CVV are never stored. Payment provider tokens are stored instead.

**Cache usage (Redis):**
- Key: `nexora:payment:<paymentId>` — TTL 300 seconds — caches payment status.
- Key: `nexora:idempotency:<key>` — TTL 24 hours — tracks processed idempotency keys.

**Kafka:**
- Produces: `payment.initiated`, `payment.completed`, `payment.failed`.
- Consumes: `order.created`.

### 6. Subscription Service (`subscription-service`)

**Owner:** Backend Engineering  
**Port:** 8085  
**Database:** `subscription_schema` — tables: `subscriptions`, `plans`, `billing_cycles`

**Responsibilities:**
- Subscription creation and plan management.
- Subscription renewals and billing cycle tracking.
- Subscription cancellation and reactivation.

**Cache usage (Redis):**
- Key: `nexora:subscription:<subscriptionId>` — TTL 300 seconds — caches subscription details.
- Key: `nexora:tenant:active-subscription:<tenantId>` — TTL 600 seconds — caches active subscription per tenant.

**Kafka:**
- Produces: `subscription.created`, `subscription.renewed`, `subscription.cancelled`.
- Consumes: `payment.completed`, `payment.failed`.

### 7. Notification Service (`notification-service`)

**Owner:** Backend Engineering  
**Port:** 8086  
**Database:** `notification_schema` — tables: `notifications`, `notification_templates`

**Responsibilities:**
- Email notifications (via third-party email provider).
- In-app notifications.
- Event-driven notification processing from Kafka.

**Kafka:**
- Consumes: `order.created`, `order.confirmed`, `order.cancelled`, `payment.initiated`, `payment.completed`, `payment.failed`, `subscription.created`, `subscription.renewed`, `subscription.cancelled`, `user.invited`.
- Produces: `notification.send` (internal tracking topic).

### 8. Analytics Service (`analytics-service`)

**Owner:** Backend Engineering  
**Port:** 8087  
**Database:** `analytics_schema` — tables: `aggregated_metrics`, `tenant_dashboards`

**Responsibilities:**
- Aggregated reporting and business metrics.
- Tenant-specific dashboards.
- Consumes events to build read models for dashboards.

**Kafka:**
- Consumes: `order.created`, `order.confirmed`, `order.cancelled`, `payment.completed`, `subscription.created`, `subscription.renewed`, `subscription.cancelled`.

## Inter-Service Communication Rules

1. **Synchronous REST:** Used for request/response flows where the caller needs an immediate result (e.g., create order → get order ID).
2. **Asynchronous Kafka:** Used for event-driven updates where the caller does not need an immediate result (e.g., order created → send notification).
3. **No direct database access:** Service A never queries Service B's database. Service A calls Service B's REST API or consumes its Kafka events.
4. **Circuit breakers:** REST calls between services use Resilience4j circuit breakers with fallback responses.

## Failure Handling Between Services

| Downstream Unavailable | Caller Behavior | User Impact |
|------------------------|-----------------|-------------|
| Payment Service down | Order Service returns 502; order stays `PENDING`; retried via circuit breaker | Order creation delayed, not lost |
| Notification Service down | Kafka events queued; consumers retry; DLQ after max retries | Notifications delayed |
| User Service down | Dependent services return cached data or 503 | Degraded experience |
| Kafka broker down | Producers buffer; consumers pause; alerts fire | Event processing paused |

See `troubleshooting/` for detailed per-domain troubleshooting.

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-10 | Backend Engineering | Initial microservices architecture |
| 1.1 | 2026-11-25 | Backend Engineering | Added cache usage and failure handling |
| 1.2 | 2026-12-24 | Backend Engineering | Added inter-service communication rules |

## Related Documents

- `architecture/system-overview.md` — High-level deployment topology
- `architecture/service-dependencies.md` — Service dependency matrix
- `architecture/event-driven-architecture.md` — Kafka topics and events
- `api/api-conventions.md` — API conventions
- `database/database-architecture.md` — Database per service design