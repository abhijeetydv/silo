---
document_id: DOC-022
title: Notification API
version: 1.1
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

# Notification API

## Purpose

Document the Notification Service API contract for sending email and in-app notifications. Base URL: `https://api.nexora.example.com/api/v1/notifications`.

## Service Overview

- **Service:** Notification Service (`notification-service`)
- **Owner:** Backend Engineering
- **Database schema:** `notification_schema` (`notifications`, `notification_templates`)
- **Port:** 8086
- **Authentication:** Required (Bearer JWT) on all endpoints.
- **Tenant isolation:** All queries scoped by `tenant_id` from JWT claim.
- **Primary trigger:** Event-driven via Kafka (most notifications are triggered by events from other services, not direct API calls).

## Notification Channels

| Channel | Description |
|---------|-------------|
| `email` | Email via third-party provider |
| `in_app` | In-app notification (stored, retrieved via API) |
| `sms` | Planned, not yet implemented |

## Endpoints

### 1. POST /api/v1/notifications

Send a notification directly (manual trigger).

**Authentication:** Yes  
**Required roles:** `USER`, `MANAGER`, `ADMIN`  
**Rate limit:** 30 req/min per tenant  
**Idempotency:** Required (`Idempotency-Key` header)

**Request headers:**

- `Idempotency-Key: <unique-key>` — required

**Request body:**

```json
{
  "recipientUserId": "usr_10024",
  "channel": "email",
  "templateId": "welcome_email",
  "templateData": {
    "userName": "New User",
    "tenantName": "Acme Corp",
    "loginUrl": "https://app.nexora.example.com/login"
  },
  "tenantId": "tenant_1001"
}
```

**Validation rules:**
- `recipientUserId`: required, must be in the same tenant.
- `channel`: required, one of `email`, `in_app`.
- `templateId`: required, must reference an existing template.
- `templateData`: object with data for template rendering.
- `tenantId`: required, must match the caller's tenant.

**Success response (202 Accepted):**

```json
{
  "notificationId": "not_90001",
  "status": "QUEUED",
  "channel": "email",
  "recipientUserId": "usr_10024",
  "createdAt": "2026-12-24T10:45:00Z"
}
```

Notifications are processed asynchronously; status transitions from `QUEUED` to `SENT` or `FAILED`.

**Kafka event:** Publishes `notification.send` (internal tracking).

**Error responses:**

| Status | Code | Meaning |
|--------|------|---------|
| 400 | `VALIDATION_ERROR` | Validation failed |
| 401 | `UNAUTHORIZED` | Missing or invalid token |
| 403 | `FORBIDDEN` | Wrong tenant or insufficient role |
| 404 | `NOT_FOUND` | Template not found or user not in tenant |
| 409 | `CONFLICT` | Idempotency key mismatch |
| 429 | `TOO_MANY_REQUESTS` | Rate limit exceeded |
| 500 | `INTERNAL_SERVER_ERROR` | Unexpected error |

**Example cURL:**

```bash
curl -X POST https://api.nexora.example.com/api/v1/notifications \
  -H "Authorization: Bearer eyJhbGciOiJSUzI1NiIsInR5cCI6..." \
  -H "Content-Type: application/json" \
  -H "Idempotency-Key: idem_not_001" \
  -H "X-Correlation-Id: req_800" \
  -d '{"recipientUserId":"usr_10024","channel":"email","templateId":"welcome_email","templateData":{"userName":"New User","tenantName":"Acme Corp"}}'
```

### 2. GET /api/v1/notifications

List in-app notifications for the current user.

**Authentication:** Yes  
**Required roles:** Any authenticated user  
**Rate limit:** 100 req/min per tenant

**Query parameters:**

| Parameter | Type | Default | Description |
|-----------|------|---------|-------------|
| `page` | Integer | 0 | Zero-based page |
| `size` | Integer | 20 | Page size (max 100) |
| `read` | Boolean | — | Filter by read status |
| `channel` | String | — | Filter by channel |

**Success response (200 OK):** Paginated list of notifications:

```json
{
  "content": [
    {
      "notificationId": "not_90001",
      "channel": "in_app",
      "subject": "Order Confirmed",
      "message": "Your order ord_50023 has been confirmed.",
      "read": false,
      "createdAt": "2026-12-24T10:45:00Z",
      "readAt": null
    }
  ],
  "pageable": { ... },
  "totalElements": 5,
  "totalPages": 1
}
```

### 3. PATCH /api/v1/notifications/{notificationId}/read

Mark a notification as read.

**Authentication:** Yes  
**Required roles:** Any authenticated user  
**Rate limit:** 50 req/min per tenant

**Path parameters:**

| Parameter | Type | Description |
|-----------|------|-------------|
| `notificationId` | String | UUID of the notification |

**Tenant isolation:** Notification must belong to the caller's tenant.

**Success response (200 OK):**

```json
{
  "notificationId": "not_90001",
  "read": true,
  "readAt": "2026-12-24T11:00:00Z"
}
```

### 4. GET /api/v1/notifications/templates

List available notification templates.

**Authentication:** Yes  
**Required roles:** `MANAGER`, `ADMIN`  
**Rate limit:** 100 req/min per tenant

**Success response (200 OK):**

```json
{
  "templates": [
    { "templateId": "welcome_email", "channel": "email", "name": "Welcome Email" },
    { "templateId": "order_confirmed", "channel": "email", "name": "Order Confirmed" },
    { "templateId": "payment_failed", "channel": "email", "name": "Payment Failed" },
    { "templateId": "subscription_renewed", "channel": "in_app", "name": "Subscription Renewed" }
  ]
}
```

## Event-Driven Notifications

Most notifications are triggered by Kafka events from other services. The Notification Service consumes:

| Topic | Notification Triggered |
|-------|----------------------|
| `user.invited` | Welcome email to invited user |
| `order.created` | Order confirmation email |
| `order.confirmed` | Order confirmed in-app notification |
| `order.cancelled` | Order cancellation email |
| `payment.initiated` | Payment processing email |
| `payment.completed` | Payment success email |
| `payment.failed` | Payment failure email |
| `subscription.created` | Subscription welcome email |
| `subscription.renewed` | Renewal receipt |
| `subscription.cancelled` | Cancellation confirmation |

Each event includes `tenantId` and `correlationId` for tracing and tenant isolation.

## Notification Statuses

| Status | Description |
|--------|-------------|
| `QUEUED` | Notification accepted, awaiting processing |
| `SENT` | Notification successfully delivered |
| `FAILED` | Delivery failed; may be retried |
| `READ` | In-app notification read by user |

## Related Documents

- `architecture/event-driven-architecture.md` — Kafka events consumed by Notification Service
- `architecture/service-dependencies.md` — Notification Service dependencies
- `api/api-conventions.md` — General API conventions
- `database/database-schema.md` — `notifications` and `notification_templates` tables

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Backend Engineering | Initial notification API |
| 1.1 | 2026-12-24 | Backend Engineering | Added event-driven notifications table and cURL example |