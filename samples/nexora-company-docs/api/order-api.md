---
document_id: DOC-019
title: Order API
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

# Order API

## Purpose

Document the Order Service API contract for order creation, lifecycle management, cancellation, and history. Base URL: `https://api.nexora.example.com/api/v1/orders`.

## Service Overview

- **Service:** Order Service (`order-service`)
- **Owner:** Backend Engineering
- **Database schema:** `order_schema` (`orders`, `order_items`)
- **Port:** 8083
- **Authentication:** Required (Bearer JWT) on all endpoints.
- **Tenant isolation:** All queries scoped by `tenant_id` from JWT claim.

## Order Statuses

| Status | Description |
|--------|-------------|
| `PENDING` | Order created, awaiting payment |
| `CONFIRMED` | Payment initiated, order confirmed |
| `PROCESSING` | Order being processed |
| `COMPLETED` | Order fulfilled and completed |
| `CANCELLED` | Order cancelled before completion |
| `FAILED` | Order failed (e.g., payment failure) |

## Endpoints

### 1. POST /api/v1/orders

Create a new order.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 50 req/min per tenant  
**Idempotency:** Required (`Idempotency-Key` header)

**Request headers:**

- `Idempotency-Key: <unique-key>` — required
- `X-Correlation-Id: <id>` — required

**Request body:**

```json
{
  "customerId": "cus_10023",
  "items": [
    {
      "productId": "prod_100",
      "quantity": 2,
      "unitPrice": 599.00
    },
    {
      "productId": "prod_200",
      "quantity": 1,
      "unitPrice": 1299.00
    }
  ],
  "currency": "INR",
  "shippingAddress": {
    "street": "123 MG Road",
    "city": "Bengaluru",
    "state": "Karnataka",
    "postalCode": "560001",
    "country": "IN"
  }
}
```

**Validation rules:**
- `customerId`: required, must belong to the tenant.
- `items`: required, min 1 item, max 100 items.
- `items[].productId`: required, non-empty.
- `items[].quantity`: required, integer, min 1.
- `items[].unitPrice`: required, positive decimal.
- `currency`: required, ISO 4217 3-letter code (e.g., `INR`, `USD`).
- `shippingAddress`: required object.

**Success response (201 Created):**

```json
{
  "orderId": "ord_50023",
  "customerId": "cus_10023",
  "tenantId": "tenant_1001",
  "status": "PENDING",
  "totalAmount": 2497.00,
  "currency": "INR",
  "createdAt": "2026-12-24T10:30:00Z",
  "updatedAt": "2026-12-24T10:30:00Z"
}
```

**Kafka event:** Publishes `order.created` (see `architecture/event-driven-architecture.md`).

**Idempotency behavior:** If the same `Idempotency-Key` is reused with an identical body, returns the cached 201 response without creating a duplicate order.

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Insufficient role |
| 409 | `CONFLICT` | Idempotency key already used with different body |
| 422 | `UNPROCESSABLE_ENTITY` | Customer not in tenant or invalid items |
| 429 | `TOO_MANY_REQUESTS` | Rate limit exceeded |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |
| 503 | `SERVICE_UNAVAILABLE` | Payment service unavailable |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/orders \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: idem_550e8400-e29b-41d4-a716-446655440000" \
  -H "X-Correlation-Id: req_600" \
  -d '{"customerId":"cus_10023","items":[{"productId":"prod_100","quantity":2,"unitPrice":599.00}],"currency":"INR"}'
```

### 2. GET /api/v1/orders/{orderId}

Retrieve an order by ID.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `orderId` | String | UUID of the order |

**Tenant isolation:** Order must belong to the caller's tenant.

**Success response (200 OK):**

```json
{
  "orderId": "ord_50023",
  "customerId": "cus_10023",
  "tenantId": "tenant_1001",
  "status": "PROCESSING",
  "totalAmount": 2497.00,
  "currency": "INR",
  "items": [
    { "productId": "prod_100", "quantity": 2, "unitPrice": 599.00 },
    { "productId": "prod_200", "quantity": 1, "unitPrice": 1299.00 }
  ],
  "shippingAddress": { ... },
  "createdAt": "2026-12-24T10:30:00Z",
  "updatedAt": "2026-12-24T10:45:00Z"
}
```

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Order belongs to another tenant |
| 404 | `NOT_FOUND` | Order not found |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |

### 3. GET /api/v1/orders

List orders for the current tenant.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Query parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `page` | Integer | 0 | Zero-based page |
| `size` | Integer | 20 | Page size (max 100) |
| `sort` | String | `createdAt,desc` | Sort field,direction |
| `status` | String | — | Filter by status |
| `customerId` | String | — | Filter by customer |
| `fromDate` | String | — | ISO 8601 start date |
| `toDate` | String | — | ISO 8601 end date |

**Success response (200 OK):** Paginated list of orders.

### 4. PATCH /api/v1/orders/{orderId}/cancel

Cancel an order.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 20 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `orderId` | String | UUID of the order |

**Request body:**

```json
{
  "reason": "Customer request"
}
```

**Valid transition:** Only `PENDING` or `CONFIRMED` orders can be cancelled. Cancelling triggers refund if payment was initiated.

**Success response (200 OK):**

```json
{
  "orderId": "ord_50023",
  "status": "CANCELLED",
  "updatedAt": "2026-12-24T11:00:00Z"
}
```

**Kafka event:** Publishes `order.cancelled`.

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Order belongs to another tenant |
| 404 | `NOT_FOUND` | Order not found |
| 422 | `UNPROCESSABLE_ENTITY` | Order cannot be cancelled (wrong status) |

### 5. GET /api/v1/orders/{orderId}/history

Retrieve order status transition history.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `orderId` | String | UUID of the order |

**Success response (200 OK):**

```json
{
  "orderId": "ord_50023",
  "history": [
    { "status": "PENDING", "changedAt": "2026-12-24T10:30:00Z", "changedBy": "usr_10023" },
    { "status": "CONFIRMED", "changedAt": "2026-12-24T10:35:00Z", "changedBy": "system" },
    { "status": "PROCESSING", "changedAt": "2026-12-24T10:40:00Z", "changedBy": "system" }
  ]
}
```

## Order Lifecycle Transitions

| From → To | Trigger |
|-----------|---------|
| → `PENDING` | Order created |
| `PENDING` → `CONFIRMED` | Payment initiated |
| `CONFIRMED` → `PROCESSING` | Payment processing |
| `PROCESSING` → `COMPLETED` | Payment completed |
| `PENDING`/`CONFIRMED` → `CANCELLED` | User cancellation |
| Any → `FAILED` | Payment failure |

## Related Documents

- `api/payment-api.md` — Payment API (order depends on payment)
- `architecture/event-driven-architecture.md` — Order events
- `architecture/service-dependencies.md` → Order Service dependencies
- `database/database-schema.md` — `orders` and `order_items` tables

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-12 | Backend Engineering | Initial order API |
| 1.1 | 2026-11-20 | Backend Engineering | Added idempotency and history endpoint |
| 1.2 | 2026-12-24 | Backend Engineering | Added lifecycle transitions and rate limits |