---
document_id: DOC-021
title: Subscription API
version: 1.2
last_updated: 2026-12-24
owner: Backend Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: api
status: active
---

# Subscription API

## Purpose

Document the Subscription Service API contract for subscription creation, plan management, renewals, billing cycles, and cancellation. Base URL: `https://api.nexora.example.com/api/v1/subscriptions`.

## Service Overview

- **Service:** Subscription Service (`subscription-service`)
- **Owner:** Backend Engineering
- **Database schema:** `subscription_schema` (`subscriptions`, `plans`, `billing_cycles`)
- **Port:** 8085
- **Authentication:** Required (Bearer JWT) on all endpoints.
- **Tenant isolation:** All queries scoped by `tenant_id` from JWT claim.

## Subscription Statuses

| Status | Description |
|--------|-------------|
| `ACTIVE` | Subscription is active and billing |
| `PAST_DUE` | Payment failed; grace period |
| `CANCELLED` | Subscription cancelled |
| `EXPIRED` | Subscription ended without renewal |
| `TRIAL` | Trial period active |

## Plans

| Plan ID | Name | Price (INR/month) | Users Included | Features |
|---------|------|-------------------|----------------|----------|
| `plan_starter` | Starter | 499 | 5 | Core features |
| `plan_professional` | Professional | 1499 | 25 | Core + analytics |
| `plan_enterprise` | Enterprise | 4999 | 100 | All features + priority support |

## Endpoints

### 1. GET /api/v1/subscriptions/plans

List available subscription plans.

**Authentication:** Yes  
**Required roles:** Any authenticated user  
**Rate limit:** 100 req/min per tenant

**Success response (200 OK):**

```json
{
  "plans": [
    {
      "planId": "plan_starter",
      "name": "Starter",
      "price": 499.00,
      "currency": "INR",
      "billingCycle": "MONTHLY",
      "usersIncluded": 5,
      "features": ["orders", "payments", "basic-reports"]
    },
    {
      "planId": "plan_professional",
      "name": "Professional",
      "price": 1499.00,
      "currency": "INR",
      "billingCycle": "MONTHLY",
      "usersIncluded": 25,
      "features": ["orders", "payments", "analytics", "priority-support"]
    },
    {
      "planId": "plan_enterprise",
      "name": "Enterprise",
      "price": 4999.00,
      "currency": "INR",
      "billingCycle": "MONTHLY",
      "usersIncluded": 100,
      "features": ["all"]
    }
  ]
}
```

### 2. GET /api/v1/subscriptions/me

Retrieve the current tenant's active subscription.

**Authentication:** Yes  
**Required roles:** Any authenticated user  
**Rate limit:** 100 req/min per tenant

**Success response (200 OK):**

```json
{
  "subscriptionId": "sub_60001",
  "tenantId": "tenant_1001",
  "planId": "plan_professional",
  "status": "ACTIVE",
  "currentPeriodStart": "2026-12-01T00:00:00Z",
  "currentPeriodEnd": "2026-12-31T23:59:59Z",
  "trialEndsAt": null,
  "cancelledAt": null,
  "autoRenew": true,
  "createdAt": "2026-11-01T08:00:00Z",
  "updatedAt": "2026-11-01T08:00:00Z"
}
```

If no subscription exists, returns `404 NOT_FOUND`.

### 3. POST /api/v1/subscriptions

Create a new subscription for the tenant.

**Authentication:** Yes  
**Required roles:** `ADMIN`  
**Rate limit:** 10 req/min per tenant  
**Idempotency:** Required

**Request headers:**

- `Idempotency-Key: <unique-key>` — required

**Request body:**

```json
{
  "planId": "plan_professional",
  "billingCycle": "MONTHLY",
  "paymentMethodId": "pm_12345",
  "trialDays": 14
}
```

**Validation rules:**
- `planId`: required, must be a valid plan.
- `billingCycle`: required, `MONTHLY` or `ANNUAL`.
- `paymentMethodId`: required, tokenized payment method.
- `trialDays`: optional, integer, min 0, max 30.

**Success response (201 Created):**

```json
{
  "subscriptionId": "sub_60001",
  "tenantId": "tenant_1001",
  "planId": "plan_professional",
  "status": "TRIAL",
  "currentPeriodStart": "2026-12-24T10:00:00Z",
  "currentPeriodEnd": "2027-01-23T23:59:59Z",
  "trialEndsAt": "2027-01-07T23:59:59Z",
  "autoRenew": true,
  "createdAt": "2026-12-24T10:00:00Z"
}
```

**Kafka event:** Publishes `subscription.created`.

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Insufficient role |
| 409 | `CONFLICT` | Active subscription already exists |
| 422 | `UNPROCESSABLE_ENTITY` | Invalid plan or billing cycle |

### 4. PATCH /api/v1/subscriptions/{subscriptionId}/plan

Change the subscription plan.

**Authentication:** Yes  
**Required roles:** `ADMIN`  
**Rate limit:** 10 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `subscriptionId` | String | UUID of the subscription |

**Request body:**

```json
{
  "planId": "plan_enterprise",
  "effectiveImmediately": true
}
```

**Success response (200 OK):**

```json
{
  "subscriptionId": "sub_60001",
  "planId": "plan_enterprise",
  "status": "ACTIVE",
  "effectiveAt": "2026-12-24T11:00:00Z"
}
```

### 5. PATCH /api/v1/subscriptions/{subscriptionId}/cancel

Cancel a subscription.

**Authentication:** Yes  
**Required roles:** `ADMIN`  
**Rate limit:** 10 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `subscriptionId` | String | UUID of the subscription |

**Request body:**

```json
{
  "effectiveAtPeriodEnd": true
}
```

**Success response (200 OK):**

```json
{
  "subscriptionId": "sub_60001",
  "status": "CANCELLED",
  "cancelledAt": "2026-12-24T11:05:00Z",
  "accessUntil": "2026-12-31T23:59:59Z"
}
```

**Kafka event:** Publishes `subscription.cancelled`.

When `effectiveAtPeriodEnd` is true, the subscription remains active until the period end, then transitions to `EXPIRED`.

### 6. GET /api/v1/subscriptions/{subscriptionId}/billing-cycles

List billing cycles for a subscription.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `subscriptionId` | String | UUID of the subscription |

**Success response (200 OK):**

```json
{
  "subscriptionId": "sub_60001",
  "billingCycles": [
    {
      "cycleId": "bc_70001",
      "periodStart": "2026-11-01T00:00:00Z",
      "periodEnd": "2026-11-30T23:59:59Z",
      "amount": 1499.00,
      "currency": "INR",
      "status": "PAID",
      "paidAt": "2026-11-01T08:00:00Z"
    }
  ]
}
```

## Renewal Process

Subscription renewals are triggered by a scheduled job in the Subscription Service:

1. Job scans for subscriptions whose `currentPeriodEnd` is within 24 hours.
2. For each, it attempts payment via the Payment Service.
3. On success:
   - Extends `currentPeriodStart`/`currentPeriodEnd`.
   - Publishes `subscription.renewed`.
4. On failure:
   - Sets status to `PAST_DUE`.
   - Publishes `payment.failed` (via Payment Service).
   - Retries on days 1, 3, and 7 of the grace period.

## Related Documents

- `api/payment-api.md` — Payment API (renewals trigger payments)
- `architecture/event-driven-architecture.md` — Subscription events
- `architecture/service-dependencies.md` — Subscription Service dependencies
- `database/database-schema.md` — `subscriptions`, `plans`, `billing_cycles` tables

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-18 | Backend Engineering | Initial subscription API |
| 1.1 | 2026-11-25 | Backend Engineering | Added billing cycles and renewal process |
| 1.2 | 2026-12-24 | Backend Engineering | Added rate limits and idempotency |