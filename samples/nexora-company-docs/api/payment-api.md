---
document_id: DOC-020
title: Payment API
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

# Payment API

## Purpose

Document the Payment Service API contract for payment initiation, status tracking, refunds, and reconciliation. Base URL: `https://api.nexora.example.com/api/v1/payments`.

## Service Overview

- **Service:** Payment Service (`payment-service`)
- **Owner:** Backend Engineering
- **Database schema:** `payment_schema` (`payments`, `refunds`)
- **Port:** 8084
- **Authentication:** Required (Bearer JWT) on all endpoints.
- **Tenant isolation:** All queries scoped by `tenant_id` from JWT claim.
- **PCI scope:** Raw card numbers (PAN) and CVV are never stored. Payment provider tokens are used instead.

## Payment Statuses

| Status | Description |
|--------|-------------|
| `INITIATED` | Payment requested, awaiting provider response |
| `PROCESSING` | Payment provider is processing |
| `COMPLETED` | Payment succeeded |
| `FAILED` | Payment failed |
| `REFUNDED` | Payment fully refunded |
| `PARTIALLY_REFUNDED` | Payment partially refunded |

## Endpoints

### 1. POST /api/v1/payments

Initiate a payment for an order.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 20 req/min per tenant  
**Idempotency:** Required (`Idempotency-Key` header)

**Request headers:**

- `Idempotency-Key: <unique-key>` — required
- `X-Correlation-Id: <id>` — required

**Request body:**

```json
{
  "orderId": "ord_50023",
  "amount": 2497.00,
  "currency": "INR",
  "paymentMethod": "card",
  "paymentProviderToken": "tok_visa_12345",
  "customerId": "cus_10023"
}
```

**Validation rules:**
- `orderId`: required, must belong to the tenant.
- `amount`: required, positive decimal, must match order total.
- `currency`: required, ISO 4217 code.
- `paymentMethod`: required, one of `card`, `upi`, `netbanking`, `wallet`.
- `paymentProviderToken`: required, tokenized payment credential (never raw card data).
- `customerId`: required, must belong to the tenant.

**Security:** `paymentProviderToken` is a token from the payment provider (e.g., Stripe/Razorpay token). Raw PAN and CVV are never accepted or stored.

**Success response (201 Created):**

```json
{
  "paymentId": "pay_90012",
  "orderId": "ord_50023",
  "tenantId": "tenant_1001",
  "amount": 2497.00,
  "currency": "INR",
  "status": "INITIATED",
  "providerTransactionId": "prov_txn_888",
  "createdAt": "2026-12-24T10:35:00Z",
  "updatedAt": "2026-12-24T10:35:00Z"
}
```

**Kafka event:** Publishes `payment.initiated`.

**Idempotency behavior:** Same key + same body returns cached response; different body with same key returns 409.

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Order belongs to another tenant |
| 404 | `NOT_FOUND` | Order not found |
| 409 | `CONFLICT` | Idempotency key mismatch or payment already exists |
| 422 | `UNPROCESSABLE_ENTITY` | Amount mismatch or invalid payment method |
| 429 | `TOO_MANY_REQUESTS` | Rate limit exceeded |
| 502 | `SERVICE_UNAVAILABLE` | Payment provider unavailable |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/payments \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: idem_pay_998877" \
  -H "X-Correlation-Id: req_700" \
  -d '{"orderId":"ord_50023","amount":2497.00,"currency":"INR","paymentMethod":"card","paymentProviderToken":"tok_visa_12345","customerId":"cus_10023"}'
```

### 2. GET /api/v1/payments/{paymentId}

Retrieve a payment by ID.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `paymentId` | String | UUID of the payment |

**Tenant isolation:** Payment must belong to the caller's tenant.

**Success response (200 OK):**

```json
{
  "paymentId": "pay_90012",
  "orderId": "ord_50023",
  "tenantId": "tenant_1001",
  "amount": 2497.00,
  "currency": "INR",
  "status": "COMPLETED",
  "providerTransactionId": "prov_txn_888",
  "createdAt": "2026-12-24T10:35:00Z",
  "updatedAt": "2026-12-24T10:38:00Z"
}
```

### 3. GET /api/v1/payments

List payments for the current tenant.

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Query parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `page` | Integer | 0 | Zero-based page |
| `size` | Integer | 20 | Page size (max 100) |
| `status` | String | — | Filter by payment status |
| `orderId` | String | — | Filter by order |
| `fromDate` | String | — | ISO 8601 start |
| `toDate` | String | — | ISO 8601 end |

**Success response (200 OK):** Paginated list of payments.

### 4. POST /api/v1/payments/{paymentId}/refund

Request a refund for a payment.

**Authentication:** Yes  
**Required roles:** `MANAGER`, `ADMIN`  
**Rate limit:** 10 req/min per tenant  
**Idempotency:** Required

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `paymentId` | String | UUID of the payment |

**Request body:**

```json
{
  "amount": 2497.00,
  "reason": "Customer request",
  "idempotencyKey": "idem_refund_001"
}
```

**Validation rules:**
- `amount`: required, positive, must not exceed payment amount.
- `reason`: required, min 1, max 200 characters.
- `idempotencyKey`: required, unique per refund request.

**Success response (202 Accepted):**

```json
{
  "refundId": "ref_80001",
  "paymentId": "pay_90012",
  "amount": 2497.00,
  "currency": "INR",
  "status": "REQUESTED",
  "createdAt": "2026-12-24T11:00:00Z"
}
```

Refunds are processed asynchronously; status transitions from `REQUESTED` to `COMPLETED` or `FAILED`.

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Insufficient role or wrong tenant |
| 404 | `NOT_FOUND` | Payment not found |
| 422 | `UNPROCESSABLE_ENTITY` | Amount exceeds payment or payment not completed |
| 409 | `CONFLICT` | Refund already requested |

### 5. GET /api/v1/payments/reconcile

Reconcile payments with the external payment provider (admin only).

**Authentication:** Yes  
**Required roles:** `ADMIN`  
**Rate limit:** 5 req/min per tenant

**Query parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `fromDate` | String | — | ISO 8601 start date |
| `toDate` | String | — | ISO 8601 end date |

**Success response (200 OK):**

```json
{
  "reconciliationId": "rec_9001",
  "fromDate": "2026-12-01",
  "toDate": "2026-12-24",
  "totalPayments": 150,
  "totalAmount": 450000.00,
  "matched": 148,
  "unmatched": 2,
  "currency": "INR",
  "generatedAt": "2026-12-24T12:00:00Z"
}
```

## Payment Flow

1. Client calls `POST /api/v1/payments` with `Idempotency-Key`.
2. Payment Service validates, stores `INITIATED` payment, publishes `payment.initiated`.
3. Payment Service calls external payment provider with token.
4. On provider response, Payment Service updates status to `COMPLETED` or `FAILED`.
5. Payment Service publishes `payment.completed` or `payment.failed`.
6. Order Service consumes the event and updates order status.

## Related Documents

- `api/order-api.md` — Order API (payment depends on order)
- `architecture/event-driven-architecture.md` — Payment events
- `architecture/service-dependencies.md` — Payment Service dependencies
- `security/role-based-access-control.md` — RBAC for refund/reconcile

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-15 | Backend Engineering | Initial payment API |
| 1.1 | 2026-11-20 | Backend Engineering | Added refund and reconcile endpoints |
| 1.2 | 2026-12-24 | Backend Engineering | Added PCI scope and idempotency details |