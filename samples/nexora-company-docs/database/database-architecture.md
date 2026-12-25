---
document_id: DOC-023
title: Database Architecture — Multi-Tenant PostgreSQL Design
version: 1.2
last_updated: 2026-12-24
owner: Database Administration
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: database
status: active
---

# Database Architecture — Multi-Tenant PostgreSQL Design

## Purpose

Describe the database architecture for Nexora Cloud, including the database-per-service pattern, tenant isolation strategy, connection pooling, transaction management, and backup/restore approach. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Overview

Nexora Cloud uses **PostgreSQL 16** (managed via Amazon RDS) as the primary relational database. Each microservice owns a dedicated database schema, enforcing the database-per-service pattern. No service directly accesses another service's schema.

## Deployment Topology

| Component | Technology | Configuration |
|-----------|-----------|---------------|
| Primary database | Amazon RDS for PostgreSQL 16 | db.r6g.large, Multi-AZ |
| Read replicas | Amazon RDS PostgreSQL Read Replica | 1 replica in `ap-south-1b` |
| Connection pooling | HikariCP (via Spring Boot) | Per-service pool |
| Migrations | Flyway | Versioned SQL migrations |
| Backups | Automated RDS snapshots + PITR | Daily snapshots, 35-day retention |

## Database-per-Service Pattern

Each service owns exactly one schema. Cross-schema foreign keys and joins are prohibited. Services communicate via REST or Kafka, never via shared tables.

| Schema | Owning Service | Key Tables |
|--------|---------------|------------|
| `auth_schema` | Authentication Service | `users`, `refresh_tokens`, `password_reset_tokens` |
| `user_schema` | User Service | `tenants`, `tenant_memberships`, `user_profiles`, `roles` |
| `order_schema` | Order Service | `orders`, `order_items` |
| `payment_schema` | Payment Service | `payments`, `refunds` |
| `subscription_schema` | Subscription Service | `subscriptions`, `plans`, `billing_cycles` |
| `notification_schema` | Notification Service | `notifications`, `notification_templates` |
| `analytics_schema` | Analytics Service | `aggregated_metrics`, `tenant_dashboards` |

## Connection Configuration

Each Spring Boot service configures its own HikariCP connection pool:

```yaml
spring:
  datasource:
    url: jdbc:postgresql://nexora-rds.cluster-xyz.ap-south-1.rds.amazonaws.com:5432/nexora
    username: nexora_order_service
    password: "{cipher}AWS_SECRET_MANAGER_REFERENCE"
    hikari:
      maximum-pool-size: 10
      minimum-idle: 2
      connection-timeout: 5000
      idle-timeout: 300000
      max-lifetime: 1800000
      leak-detection-threshold: 60000
  jpa:
    properties:
      hibernate:
        default_schema: order_schema
        ddl-auto: validate
```

Pool sizing guideline: `maximum-pool-size = (number of cores × 2) + 1`, capped at 20 per service to avoid overwhelming the RDS instance.

## Tenant Isolation

All tenant-owned tables include a `tenant_id` column (UUID). Every query must filter by `tenant_id`.

### Table-Level Tenant Isolation Pattern

```sql
CREATE TABLE order_schema.orders (
    order_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    total_amount DECIMAL(12,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'INR',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_orders_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id)
);

CREATE INDEX idx_orders_tenant_id ON order_schema.orders(tenant_id);
CREATE INDEX idx_orders_tenant_status ON order_schema.orders(tenant_id, status);
```

The composite index `(tenant_id, status)` supports the common query pattern "list orders for a tenant with status X."

### Application-Level Enforcement

The `TenantContext` (thread-local) holds the current tenant ID from the JWT. Every repository method must scope queries by `tenantId`:

```java
public interface OrderRepository extends JpaRepository<Order, UUID> {
    Page<Order> findByTenantIdAndStatus(UUID tenantId, OrderStatus status, Pageable pageable);
}
```

Row-level security (RLS) is planned but not yet enforced at the database level; application-level enforcement is the current mechanism.

## Transactions and Isolation Levels

| Operation Type | Isolation Level | Propagation |
|----------------|----------------|-------------|
| Read-only queries | `READ_COMMITTED` | `SUPPORTS` |
| Order creation | `READ_COMMITTED` | `REQUIRED` |
| Payment processing | `SERIALIZABLE` | `REQUIRED` |
| Subscription renewal | `SERIALIZABLE` | `REQUIRED` |

Financial operations (payment, refund) use `SERIALIZABLE` to prevent lost updates and phantom reads. All other operations use the default `READ_COMMITTED`.

## Index Strategy

Indexes are created for:
- Primary keys (UUID, auto-indexed).
- Foreign keys (to support joins and cascade deletes).
- `tenant_id` on all tenant-owned tables (tenant isolation queries).
- Frequently filtered/sorted columns (`status`, `created_at`, `email`).
- Composite indexes for common query patterns.

Example composite index:

```sql
CREATE INDEX idx_orders_tenant_created ON order_schema.orders(tenant_id, created_at DESC);
```

Over-indexing is avoided; unused indexes are removed quarterly based on `pg_stat_user_indexes`.

## Deadlock Handling

Deadlocks can occur during concurrent payment processing or subscription renewals (SERIALIZABLE isolation). Deadlock detection is handled by PostgreSQL; one transaction is aborted with error code `40P01`.

Application handling:
- Retry the transaction up to 3 times with exponential backoff (1s, 2s, 4s).
- Log the deadlock event with correlation ID.
- Alert if deadlock rate exceeds 1% of transactions.

## Flyway Migrations

Migrations are versioned SQL files under `services/<service>/src/main/resources/db/migration/`:

| File | Description |
|------|-------------|
| `V1__create_tenants_table.sql` | Initial tenant table |
| `V2__add_user_profiles.sql` | User profiles |
| `V3__add_orders_table.sql` | Orders and order items |
| `V4__add_payment_idempotency_keys.sql` | Idempotency keys table |

Migration rules:
- Migrations are immutable once applied to any environment.
- Never edit an applied migration file.
- New changes are additive (new `V__` files).
- `ddl-auto: validate` ensures entities match the schema; Hibernate does not auto-create tables.
- Migrations run automatically on service startup via Flyway.

## Backup and Recovery

- **Automated backups:** Daily automated RDS snapshots, 35-day retention.
- **Point-in-time recovery (PITR):** Enabled; allows recovery to any second within the retention window.
- **Manual snapshots:** Taken before major releases.
- **Cross-region:** Snapshots copied to `ap-southeast-1` for disaster recovery.

Recovery procedures are documented in `devops/rollback-procedures.md` and `incidents/production-runbook.md`.

## Query Performance

Slow queries (>1 second) are logged via `log_min_duration_statement = 1000`. The DBA reviews `pg_stat_statements` weekly and optimizes missing indexes.

Common slow-query patterns and fixes:
- Missing `tenant_id` filter → forces full table scan; add index.
- `SELECT *` on large tables → replace with specific columns.
- Unbounded list queries → enforce pagination with `size` max 100.

## Related Documents

- `database/database-schema.md` — Detailed table definitions
- `database/migration-guidelines.md` — Flyway migration procedures
- `architecture/service-dependencies.md` — Database ownership
- `troubleshooting/database-errors.md` — Database troubleshooting
- `devops/rollback-procedures.md` — Database rollback procedures

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-01 | Database Administration | Initial database architecture |
| 1.1 | 2026-11-15 | Database Administration | Added connection pooling and isolation levels |
| 1.2 | 2026-12-24 | Database Administration | Added index strategy and deadlock handling |