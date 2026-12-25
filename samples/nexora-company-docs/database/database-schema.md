---
document_id: DOC-024
title: Database Schema — Table Definitions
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

# Database Schema — Table Definitions

## Purpose

Provide detailed DDL and column definitions for all Nexora Cloud database tables. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles. It is the authoritative source for schema design; all service schema documents must agree with this document.

## Conventions

- Primary keys are `UUID` generated with `gen_random_uuid()` (pgcrypto extension).
- `tenant_id` is `UUID` on all tenant-owned tables.
- Timestamps are `TIMESTAMP WITH TIME ZONE` with default `NOW()`.
- Soft deletes are NOT used; rows are hard-deleted or status-transitioned.
- All monetary amounts use `DECIMAL(12,2)`.

## Schema: auth_schema (Authentication Service)

### Table: users

```sql
CREATE TABLE auth_schema.users (
    user_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    email VARCHAR(255) NOT NULL UNIQUE,
    password_hash VARCHAR(255) NOT NULL,
    first_name VARCHAR(50) NOT NULL,
    last_name VARCHAR(50) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    email_verified BOOLEAN NOT NULL DEFAULT FALSE,
    failed_login_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_users_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id)
);

CREATE INDEX idx_users_tenant_id ON auth_schema.users(tenant_id);
CREATE INDEX idx_users_email ON auth_schema.users(email);
```

| Column | Type | Nullable | Description |
|--------|------|----------|-------------|
| `user_id` | UUID | NO | Primary key |
| `tenant_id` | UUID | NO | Owning tenant |
| `email` | VARCHAR(255) | NO | Unique login email |
| `password_hash` | VARCHAR(255) | NO | BCrypt hash |
| `first_name` | VARCHAR(50) | NO | |
| `last_name` | VARCHAR(50) | NO | |
| `status` | VARCHAR(20) | NO | ACTIVE, INVITED, SUSPENDED, DEACTIVATED |
| `email_verified` | BOOLEAN | NO | |
| `failed_login_attempts` | INTEGER | NO | |
| `locked_until` | TIMESTAMPTZ | YES | Account lockout expiry |

### Table: refresh_tokens

```sql
CREATE TABLE auth_schema.refresh_tokens (
    token_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_refresh_tokens_user FOREIGN KEY (user_id) REFERENCES auth_schema.users(user_id)
);

CREATE INDEX idx_refresh_tokens_user_id ON auth_schema.refresh_tokens(user_id);
CREATE INDEX idx_refresh_tokens_token_hash ON auth_schema.refresh_tokens(token_hash);
```

| Column | Type | Nullable | Description |
|--------|------|----------|-------------|
| `token_id` | UUID | NO | Primary key |
| `user_id` | UUID | NO | Owning user |
| `token_hash` | VARCHAR(255) | NO | Hashed refresh token |
| `expires_at` | TIMESTAMPTZ | NO | 7-day expiry |
| `revoked` | BOOLEAN | NO | Revoked on logout |

### Table: password_reset_tokens

```sql
CREATE TABLE auth_schema.password_reset_tokens (
    token_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL,
    token_hash VARCHAR(255) NOT NULL,
    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
    used BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_password_reset_tokens_user FOREIGN KEY (user_id) REFERENCES auth_schema.users(user_id)
);
```

## Schema: user_schema (User Service)

### Table: tenants

```sql
CREATE TABLE user_schema.tenants (
    tenant_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL,
    slug VARCHAR(100) NOT NULL UNIQUE,
    plan_id VARCHAR(50) NOT NULL DEFAULT 'plan_starter',
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_tenants_slug ON user_schema.tenants(slug);
```

| Column | Type | Nullable | Description |
|--------|------|----------|-------------|
| `tenant_id` | UUID | NO | Primary key |
| `name` | VARCHAR(100) | NO | Organization name |
| `slug` | VARCHAR(100) | NO | Unique URL slug |
| `plan_id` | VARCHAR(50) | NO | Subscription plan |
| `status` | VARCHAR(20) | NO | ACTIVE, SUSPENDED, CANCELLED |

### Table: tenant_memberships

```sql
CREATE TABLE user_schema.tenant_memberships (
    membership_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    user_id UUID NOT NULL,
    role VARCHAR(20) NOT NULL DEFAULT 'USER',
    joined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_memberships_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id),
    CONSTRAINT fk_memberships_user FOREIGN KEY (user_id) REFERENCES auth_schema.users(user_id),
    CONSTRAINT uk_membership_tenant_user UNIQUE (tenant_id, user_id)
);

CREATE INDEX idx_memberships_tenant_id ON user_schema.tenant_memberships(tenant_id);
CREATE INDEX idx_memberships_user_id ON user_schema.tenant_memberships(user_id);
```

### Table: user_profiles

```sql
CREATE TABLE user_schema.user_profiles (
    profile_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    user_id UUID NOT NULL UNIQUE,
    phone VARCHAR(20),
    avatar_url VARCHAR(500),
    time_zone VARCHAR(50) NOT NULL DEFAULT 'Asia/Kolkata',
    locale VARCHAR(10) NOT NULL DEFAULT 'en-IN',
    CONSTRAINT fk_profiles_user FOREIGN KEY (user_id) REFERENCES auth_schema.users(user_id)
);
```

### Table: roles

```sql
CREATE TABLE user_schema.roles (
    role_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    name VARCHAR(50) NOT NULL,
    description VARCHAR(255),
    CONSTRAINT fk_roles_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id),
    CONSTRAINT uk_role_tenant_name UNIQUE (tenant_id, name)
);
```

## Schema: order_schema (Order Service)

### Table: orders

```sql
CREATE TABLE order_schema.orders (
    order_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    customer_id UUID NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    total_amount DECIMAL(12,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'INR',
    shipping_address JSONB NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_orders_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id)
);

CREATE INDEX idx_orders_tenant_id ON order_schema.orders(tenant_id);
CREATE INDEX idx_orders_tenant_status ON order_schema.orders(tenant_id, status);
CREATE INDEX idx_orders_customer_id ON order_schema.orders(customer_id);
CREATE INDEX idx_orders_created_at ON order_schema.orders(created_at DESC);
```

| Column | Type | Nullable | Description |
|--------|------|----------|-------------|
| `order_id` | UUID | NO | Primary key |
| `tenant_id` | UUID | NO | Owning tenant |
| `customer_id` | UUID | NO | Customer (user) |
| `status` | VARCHAR(20) | NO | PENDING, CONFIRMED, PROCESSING, COMPLETED, CANCELLED, FAILED |
| `total_amount` | DECIMAL(12,2) | NO | Order total |
| `currency` | CHAR(3) | NO | ISO 4217 code |
| `shipping_address` | JSONB | NO | Structured address |

### Table: order_items

```sql
CREATE TABLE order_schema.order_items (
    item_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    order_id UUID NOT NULL,
    product_id VARCHAR(100) NOT NULL,
    quantity INTEGER NOT NULL CHECK (quantity > 0),
    unit_price DECIMAL(12,2) NOT NULL CHECK (unit_price >= 0),
    CONSTRAINT fk_order_items_order FOREIGN KEY (order_id) REFERENCES order_schema.orders(order_id) ON DELETE CASCADE
);

CREATE INDEX idx_order_items_order_id ON order_schema.order_items(order_id);
```

## Schema: payment_schema (Payment Service)

### Table: payments

```sql
CREATE TABLE payment_schema.payments (
    payment_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    order_id UUID NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'INR',
    status VARCHAR(20) NOT NULL DEFAULT 'INITIATED',
    payment_method VARCHAR(30) NOT NULL,
    provider_transaction_id VARCHAR(255),
    provider_token VARCHAR(255) NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_payments_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id),
    CONSTRAINT fk_payments_order FOREIGN KEY (order_id) REFERENCES order_schema.orders(order_id)
);

CREATE INDEX idx_payments_tenant_id ON payment_schema.payments(tenant_id);
CREATE INDEX idx_payments_order_id ON payment_schema.payments(order_id);
CREATE INDEX idx_payments_status ON payment_schema.payments(status);
```

| Column | Type | Nullable | Description |
|--------|------|----------|-------------|
| `payment_id` | UUID | NO | Primary key |
| `tenant_id` | UUID | NO | Owning tenant |
| `order_id` | UUID | NO | Related order |
| `amount` | DECIMAL(12,2) | NO | Payment amount |
| `status` | VARCHAR(20) | NO | INITIATED, PROCESSING, COMPLETED, FAILED, REFUNDED, PARTIALLY_REFUNDED |
| `provider_transaction_id` | VARCHAR(255) | YES | External provider reference |
| `provider_token` | VARCHAR(255) | NO | Tokenized credential (never raw PAN) |

### Table: refunds

```sql
CREATE TABLE payment_schema.refunds (
    refund_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    payment_id UUID NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'INR',
    status VARCHAR(20) NOT NULL DEFAULT 'REQUESTED',
    reason VARCHAR(200) NOT NULL,
    provider_refund_id VARCHAR(255),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_refunds_payment FOREIGN KEY (payment_id) REFERENCES payment_schema.payments(payment_id)
);
```

## Schema: subscription_schema (Subscription Service)

### Table: plans

```sql
CREATE TABLE subscription_schema.plans (
    plan_id VARCHAR(50) PRIMARY KEY,
    name VARCHAR(100) NOT NULL,
    price DECIMAL(12,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'INR',
    billing_cycle VARCHAR(20) NOT NULL DEFAULT 'MONTHLY',
    users_included INTEGER NOT NULL,
    features JSONB NOT NULL DEFAULT '[]',
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
```

### Table: subscriptions

```sql
CREATE TABLE subscription_schema.subscriptions (
    subscription_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    plan_id VARCHAR(50) NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'ACTIVE',
    current_period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    current_period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    trial_ends_at TIMESTAMP WITH TIME ZONE,
    auto_renew BOOLEAN NOT NULL DEFAULT TRUE,
    cancelled_at TIMESTAMP WITH TIME ZONE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_subscriptions_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id),
    CONSTRAINT fk_subscriptions_plan FOREIGN KEY (plan_id) REFERENCES subscription_schema.plans(plan_id)
);

CREATE INDEX idx_subscriptions_tenant_id ON subscription_schema.subscriptions(tenant_id);
CREATE INDEX idx_subscriptions_status ON subscription_schema.subscriptions(status);
```

### Table: billing_cycles

```sql
CREATE TABLE subscription_schema.billing_cycles (
    cycle_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    subscription_id UUID NOT NULL,
    period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    amount DECIMAL(12,2) NOT NULL,
    currency CHAR(3) NOT NULL DEFAULT 'INR',
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    paid_at TIMESTAMP WITH TIME ZONE,
    CONSTRAINT fk_billing_cycles_subscription FOREIGN KEY (subscription_id) REFERENCES subscription_schema.subscriptions(subscription_id)
);
```

## Schema: notification_schema (Notification Service)

### Table: notifications

```sql
CREATE TABLE notification_schema.notifications (
    notification_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    recipient_user_id UUID NOT NULL,
    channel VARCHAR(20) NOT NULL,
    subject VARCHAR(255),
    message TEXT NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'QUEUED',
    read BOOLEAN NOT NULL DEFAULT FALSE,
    read_at TIMESTAMP WITH TIME ZONE,
    template_id VARCHAR(100),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    CONSTRAINT fk_notifications_tenant FOREIGN KEY (tenant_id) REFERENCES user_schema.tenants(tenant_id)
);

CREATE INDEX idx_notifications_tenant_recipient ON notification_schema.notifications(tenant_id, recipient_user_id);
CREATE INDEX idx_notifications_status ON notification_schema.notifications(status);
```

### Table: notification_templates

```sql
CREATE TABLE notification_schema.notification_templates (
    template_id VARCHAR(100) PRIMARY KEY,
    channel VARCHAR(20) NOT NULL,
    name VARCHAR(100) NOT NULL,
    subject_template VARCHAR(500),
    body_template TEXT NOT NULL,
    is_active BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
```

## Schema: analytics_schema (Analytics Service)

### Table: aggregated_metrics

```sql
CREATE TABLE analytics_schema.aggregated_metrics (
    metric_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL,
    metric_name VARCHAR(100) NOT NULL,
    metric_value DECIMAL(18,4) NOT NULL,
    period_start TIMESTAMP WITH TIME ZONE NOT NULL,
    period_end TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_metrics_tenant_period ON analytics_schema.aggregated_metrics(tenant_id, period_start, period_end);
```

### Table: tenant_dashboards

```sql
CREATE TABLE analytics_schema.tenant_dashboards (
    dashboard_id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    tenant_id UUID NOT NULL UNIQUE,
    config JSONB NOT NULL DEFAULT '{}',
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
);
```

## Cross-Schema Foreign Keys

The following cross-schema foreign keys exist (owned by the referencing service, read-only reference):

| Referencing Table | Referenced Table | Note |
|-------------------|------------------|------|
| `auth_schema.users` | `user_schema.tenants` | Tenant ownership |
| `auth_schema.refresh_tokens` | `auth_schema.users` | Same schema |
| `user_schema.tenant_memberships` | `user_schema.tenants` | Same schema |
| `user_schema.tenant_memberships` | `auth_schema.users` | Cross-schema (read-only) |
| `order_schema.orders` | `user_schema.tenants` | Cross-schema (read-only) |
| `payment_schema.payments` | `order_schema.orders` | Cross-schema (read-only) |
| `payment_schema.payments` | `user_schema.tenants` | Cross-schema (read-only) |

No service writes to another service's tables.

## Related Documents

- `database/database-architecture.md` — Database architecture overview
- `database/migration-guidelines.md` — Flyway migration procedures
- `architecture/service-dependencies.md` — Database ownership matrix

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-01 | Database Administration | Initial schema |
| 1.1 | 2026-11-15 | Database Administration | Added payment and subscription schemas |
| 1.2 | 2026-12-24 | Database Administration | Added cross-schema FK notes and indexes |