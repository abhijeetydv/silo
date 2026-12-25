---
document_id: DOC-015
title: Event-Driven Architecture — Kafka Topics, Events, and Consumers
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

# Event-Driven Architecture — Kafka Topics, Events, and Consumers

## Purpose

Define the Kafka event-driven architecture for Nexora Cloud, including topics, event producers, consumers, payloads, serialization, retry behavior, and dead-letter handling. This document ensures all services agree on event contracts.

## Kafka Cluster Configuration

| Parameter | Value (example) |
|-----------|-----------------|
| Cluster | Amazon MSK (Managed Streaming for Kafka) |
| Kafka version | 3.x |
| Brokers | 3 (across 3 AZs in `ap-south-1`) |
| Replication factor | 3 |
| Minimum in-sync replicas | 2 |
| Default retention | 7 days |
| Serialization | JSON (UTF-8) |
| Schema validation | Confluent Schema Registry (optional, planned) |

## Event Envelope

Every Kafka event uses a common envelope:

```json
{
  "eventId": "evt_abc123",
  "eventType": "order.created",
  "eventVersion": "1.0",
  "timestamp": "2026-12-24T10:30:00Z",
  "producerService": "order-service",
  "correlationId": "req_789",
  "tenantId": "tenant_1001",
  "payload": { ... }
}
```

| Field | Type | Description |
|-------|------|-------------|
| `eventId` | String | Unique UUID for the event |
| `eventType` | String | Topic name, e.g., `order.created` |
| `eventVersion` | String | Schema version of the payload |
| `timestamp` | String | ISO 8601 UTC timestamp |
| `producerService` | String | Service that published the event |
| `correlationId` | String | Request correlation ID for tracing |
| `tenantId` | String | Tenant UUID for isolation |
| `payload` | Object | Event-specific data |

## Kafka Topic Inventory

| Topic | Producer | Consumer(s) | Event Type | Description |
|-------|----------|-------------|------------|-------------|
| `order.created` | Order Service | Payment Service, Notification Service, Analytics Service | `OrderCreatedEvent` | A new order was created |
| `order.confirmed` | Order Service | Notification Service, Analytics Service | `OrderConfirmedEvent` | Order was confirmed |
| `order.cancelled` | Order Service | Notification Service, Analytics Service | `OrderCancelledEvent` | Order was cancelled |
| `payment.initiated` | Payment Service | Order Service, Notification Service | `PaymentInitiatedEvent` | Payment was initiated |
| `payment.completed` | Payment Service | Order Service, Subscription Service, Notification Service | `PaymentCompletedEvent` | Payment completed successfully |
| `payment.failed` | Payment Service | Order Service, Subscription Service, Notification Service | `PaymentFailedEvent` | Payment failed |
| `subscription.created` | Subscription Service | Notification Service, Analytics Service | `SubscriptionCreatedEvent` | New subscription created |
| `subscription.renewed` | Subscription Service | Notification Service, Analytics Service | `SubscriptionRenewedEvent` | Subscription renewed |
| `subscription.cancelled` | Subscription Service | Notification Service, Analytics Service | `SubscriptionCancelledEvent` | Subscription cancelled |
| `user.invited` | User Service | Notification Service | `UserInvitedEvent` | User was invited to a tenant |
| `notification.send` | Notification Service | (internal) | `NotificationSendEvent` | Notification sent (tracking) |

## Event Payload Definitions

### OrderCreatedEvent

Published by Order Service when an order is created.

```json
{
  "eventId": "evt_001",
  "eventType": "order.created",
  "eventVersion": "1.0",
  "timestamp": "2026-12-24T10:30:00Z",
  "producerService": "order-service",
  "correlationId": "req_789",
  "tenantId": "tenant_1001",
  "payload": {
    "orderId": "ord_50023",
    "customerId": "cus_10023",
    "tenantId": "tenant_1001",
    "items": [
      { "productId": "prod_100", "quantity": 2, "unitPrice": 599.00 }
    ],
    "totalAmount": 1198.00,
    "currency": "INR",
    "status": "PENDING"
  }
}
```

### PaymentCompletedEvent

Published by Payment Service when a payment succeeds.

```json
{
  "eventId": "evt_002",
  "eventType": "payment.completed",
  "eventVersion": "1.0",
  "timestamp": "2026-12-24T10:35:00Z",
  "producerService": "payment-service",
  "correlationId": "req_789",
  "tenantId": "tenant_1001",
  "payload": {
    "paymentId": "pay_90012",
    "orderId": "ord_50023",
    "tenantId": "tenant_1001",
    "amount": 1198.00,
    "currency": "INR",
    "providerTransactionId": "prov_txn_888",
    "status": "COMPLETED"
  }
}
```

### UserInvitedEvent

Published by User Service when a user is invited.

```json
{
  "eventId": "evt_003",
  "eventType": "user.invited",
  "eventVersion": "1.0",
  "timestamp": "2026-12-24T10:40:00Z",
  "producerService": "user-service",
  "correlationId": "req_456",
  "tenantId": "tenant_1001",
  "payload": {
    "invitedUserId": "usr_10024",
    "invitedEmail": "newuser@example.com",
    "tenantId": "tenant_1001",
    "invitedBy": "usr_10023",
    "role": "USER"
  }
}
```

## Consumer Groups

Each consumer subscribes to topics within a consumer group named `<service-name>-consumers`:

| Consumer Group | Topics | Service |
|----------------|--------|---------|
| `payment-service-consumers` | `order.created` | Payment Service |
| `order-service-consumers` | `payment.initiated`, `payment.completed`, `payment.failed` | Order Service |
| `subscription-service-consumers` | `payment.completed`, `payment.failed` | Subscription Service |
| `notification-service-consumers` | All notification-triggering topics | Notification Service |
| `analytics-service-consumers` | Order, payment, subscription events | Analytics Service |

## Retry and Dead-Letter Queue Policy

| Parameter | Value |
|-----------|-------|
| `max.poll.records` | 500 |
| `enable.auto.commit` | false (manual commit after processing) |
| `max.retry.attempts` | 3 |
| `retry.backoff.ms` | 1000, 2000, 4000 (exponential) |
| Dead-letter topic | `<topic>.dlq` (e.g., `order.created.dlq`) |
| DLQ retention | 14 days |

When a consumer fails to process a message after 3 attempts:
1. The message is published to the corresponding DLQ topic.
2. The offset is committed so the main topic continues.
3. An alert fires in CloudWatch when DLQ depth exceeds 100 messages.

## Idempotency in Event Processing

Consumers must be idempotent because Kafka may redeliver messages. Each consumer tracks processed `eventId` values (in Redis or database) and skips already-processed events:

```java
@KafkaListener(topics = "order.created")
public void handleOrderCreated(OrderCreatedEvent event) {
    if (eventProcessor.isDuplicate(event.getEventId())) {
        log.warn("Duplicate event skipped: {}", event.getEventId());
        return;
    }
    // process event
    eventProcessor.markProcessed(event.getEventId());
}
```

## Tenant Isolation in Events

Every event payload includes `tenantId`. Consumers must filter events by the tenant they are authorized to serve. A consumer must never apply an event to a different tenant's data.

## Failure Handling

| Failure | Detection | Mitigation |
|---------|-----------|------------|
| Broker unavailable | Producer `SendException`; consumer `WakeupException` | Retry with backoff; pause consumers; alert |
| Consumer lag > 10,000 records | Prometheus `kafka_consumer_lag` metric | Scale consumer instances; alert |
| DLQ depth > 100 | CloudWatch alarm on DLQ topic | On-call investigates DLQ messages |
| Poison pill message | Consumer crashes repeatedly on same message | Move to DLQ; alert engineering |

## Related Documents

- `architecture/microservices-architecture.md` — Per-service Kafka participation
- `architecture/service-dependencies.md` — Kafka topic ownership
- `troubleshooting/kafka-errors.md` — Kafka troubleshooting
- `api/order-api.md` — Order API (produces order events)
- `api/payment-api.md` — Payment API (produces payment events)

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Backend Engineering | Initial event-driven architecture |
| 1.1 | 2026-11-25 | Backend Engineering | Added event envelopes and payload examples |
| 1.2 | 2026-12-24 | Backend Engineering | Added consumer groups, retry policy, idempotency |