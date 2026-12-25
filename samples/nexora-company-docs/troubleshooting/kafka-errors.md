---
document_id: DOC-033
title: Kafka Errors — Troubleshooting Guide
version: 1.1
last_updated: 2026-12-24
owner: Backend Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: troubleshooting
status: active
---

# Kafka Errors — Troubleshooting Guide

## Purpose

Provide step-by-step troubleshooting for Apache Kafka failures in Nexora Cloud. Covers consumer lag, failed message processing, duplicate events, dead-letter queue accumulation, and broker unavailability. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Kafka Overview

- **Cluster:** Amazon MSK (Managed Streaming for Kafka) 3.x
- **Brokers:** 3 across 3 AZs in `ap-south-1`
- **Replication factor:** 3
- **Retention:** 7 days
- **Serialization:** JSON (UTF-8)

Topics and their producers/consumers are defined in `architecture/event-driven-architecture.md`.

## Scenario 1: Consumer Lag

### Problem

A Kafka consumer group is falling behind; messages are not being processed in real time.

### Symptoms

- Prometheus metric `kafka_consumer_lag` increasing.
- Downstream effects: notifications delayed, analytics dashboards stale, subscription renewals delayed.
- Consumer logs show high processing time per batch.

### Possible Causes

1. Consumer instance is slow (long processing per message).
2. Insufficient consumer instances (parallelism too low).
3. Downstream dependency (database, external API) is slow.
4. Broker-side throttling.

### Diagnostic Commands

Check consumer lag:

```bash
kubectl exec -n nexora-production kafka-client -- \
  kafka-consumer-groups.sh --bootstrap-server broker-1.nexora-kafka.ap-south-1.amazonaws.com:9092 \
  --describe --group notification-service-consumers
```

Example output:

```
GROUP                          TOPIC           PARTITION  CURRENT-OFFSET  LOG-END-OFFSET  LAG        CONSUMER-ID
notification-service-consumers order.created   0          10500           10800           300        consumer-1
notification-service-consumers order.created   1          9800            10200           400        consumer-2
```

Check Prometheus:

```bash
# PromQL query (example)
kafka_consumer_lag{group="notification-service-consumers"}
```

### Step-by-Step Resolution

1. Identify slow consumers via logs:

```bash
kubectl logs -n nexora-production deployment/notification-service --tail=100 | grep -i "lag\|slow\|processing"
```

2. Scale consumer instances (Kubernetes deployment replicas) to increase partition parallelism:

```bash
kubectl scale -n nexora-production deployment/notification-service --replicas=6
```

3. If a downstream dependency is slow, investigate that service (e.g., database slow query).
4. Monitor lag until it returns to near zero.

### Expected Result

Consumer lag returns to <100 messages; event processing catches up.

### Escalation Conditions

- Lag >10,000 messages for >15 minutes → escalate to Backend Engineering.
- Lag growing despite scaling → possible poison pill or downstream outage.

---

## Scenario 2: Failed Message Processing

### Problem

A consumer repeatedly fails to process a specific message.

### Symptoms

- Consumer logs show exceptions for a particular `eventId`.
- Message is retried up to 3 times then sent to the dead-letter queue.
- The same error repeats across consumer instances.

### Possible Causes

1. Poison pill message (malformed payload).
2. Bug in consumer logic (null pointer, type cast).
3. Downstream service unavailable during processing.
4. Schema mismatch (event version changed).

### Diagnostic Commands

Inspect consumer logs for the failing event:

```bash
kubectl logs -n nexora-production deployment/order-service --tail=200 | grep -i "evt_abc123\|failed\|exception"
```

Example illustrative log:

```json
{
  "timestamp": "2026-12-24T10:30:00Z",
  "level": "ERROR",
  "service": "order-service",
  "message": "Failed to process event after 3 attempts",
  "eventId": "evt_abc123",
  "eventType": "payment.completed",
  "topic": "payment.completed",
  "partition": 0,
  "offset": 4521,
  "error": "NullPointerException at OrderService.handlePaymentCompleted"
}
```

### Step-by-Step Resolution

1. Identify the root cause from the stack trace.
2. Fix the consumer bug and redeploy.
3. Replay the dead-lettered message after the fix (see DLQ scenario).
4. Add schema validation for incoming events to catch malformed payloads early.

### Expected Result

Consumer processes events without errors; DLQ stops growing.

### Escalation Conditions

- Multiple event types failing → possible upstream producer issue; escalate to the producing service team.

---

## Scenario 3: Duplicate Events

### Problem

The same event is processed more than once, causing duplicate side effects.

### Symptoms

- Duplicate notifications sent to users.
- Duplicate order status transitions.
- Duplicate analytics metric increments.

### Possible Causes

1. Consumer is not idempotent (does not track processed `eventId`).
2. Kafka redelivers after a consumer crash before offset commit.
3. Retry logic re-processes an already-handled message.

### Diagnostic Steps

1. Check if the consumer tracks processed event IDs:

```java
// Expected pattern
if (eventProcessor.isDuplicate(event.getEventId())) {
    return; // skip
}
eventProcessor.markProcessed(event.getEventId());
```

2. Check logs for duplicate `eventId` processing.

### Step-by-Step Resolution

1. Ensure all consumers implement idempotency using `eventId` (stored in Redis or database with TTL).
2. Commit offsets only after successful processing (`enable.auto.commit: false`).
3. Use `ACK_MODE MANUAL_IMMEDIATE` in Spring Kafka.

### Expected Result

Duplicate events are detected and skipped; no duplicate side effects.

### Escalation Conditions

- Duplicates causing financial impact (duplicate payments) → escalate immediately to Backend Engineering.

---

## Scenario 4: Dead-Letter Queue (DLQ) Accumulation

### Problem

DLQ topics are accumulating messages that failed processing.

### Symptoms

- CloudWatch alarm: DLQ depth >100 messages.
- `topic.dlq` topics growing (e.g., `order.created.dlq`).
- Events not reaching consumers.

### Possible Causes

1. Repeated consumer failures (poison pills).
2. Consumer down for an extended period.
3. Schema mismatch after producer upgrade.

### Diagnostic Commands

Check DLQ depth:

```bash
kubectl exec -n nexora-production kafka-client -- \
  kafka-consumer-groups.sh --bootstrap-server <broker> \
  --describe --group dlq-monitor --topics order.created.dlq,payment.failed.dlq
```

Check CloudWatch alarm:

```bash
aws cloudwatch describe-alarms --alarm-name-prefix "nexora-kafka-dlq"
```

### Step-by-Step Resolution

1. Inspect DLQ messages to identify the failure pattern:

```bash
kubectl exec -n nexora-production kafka-client -- \
  kafka-console-consumer.sh --bootstrap-server <broker> \
  --topic order.created.dlq --from-beginning --timeout-ms 10000
```

2. Fix the underlying consumer issue.
3. Replay valid DLQ messages back to the main topic after the fix.
4. Purge invalid/poison-pill messages from the DLQ.

### Expected Result

DLQ depth returns to <10; failed messages reprocessed or purged.

### Escalation Conditions

- DLQ depth >1,000 or growing rapidly → escalate to Backend Engineering.

---

## Scenario 5: Broker Unavailability

### Problem

One or more Kafka brokers are unreachable.

### Symptoms

- Producers get `SendException` or `TimeoutException`.
- Consumers lose connection and rebalance.
- Event flow pauses; services log broker connection errors.

### Possible Causes

1. Broker node failure.
2. Network partition between clients and brokers.
3. Zookeeper/KRaft metadata issue.
4. Disk full on broker.

### Diagnostic Commands

Check broker status:

```bash
kubectl exec -n nexora-production kafka-client -- \
  kafka-broker-api-versions.sh --bootstrap-server <broker>:9092
```

Check MSK cluster:

```bash
aws kafka describe-cluster \
  --cluster-arn arn:aws:kafka:ap-south-1:123456789012:cluster/nexora-msk/abc123 \
  --query 'ClusterInfo.State'
```

### Step-by-Step Resolution

1. Confirm broker state via AWS MSK console/CLI.
2. If a single broker is down, MSK automatically fails over; producers/consumers reconnect to remaining brokers.
3. If all brokers are down, engage AWS support.
4. Verify client configurations use the full bootstrap server list (all brokers).

### Expected Result

Brokers return to healthy state; producers and consumers reconnect; event flow resumes.

### Escalation Conditions

- All brokers unavailable for >10 minutes → escalate to Platform Engineering and AWS support.
- Repeated broker failures → possible infrastructure issue; escalate to Platform Engineering.

---

## Kafka Health Check

```bash
# List topics
kubectl exec -n nexora-production kafka-client -- \
  kafka-topics.sh --bootstrap-server <broker>:9092 --list

# Expected: order.created, order.confirmed, payment.initiated, etc.
```

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-30 | Backend Engineering | Initial Kafka troubleshooting |
| 1.1 | 2026-12-24 | Backend Engineering | Added consumer groups, DLQ, and health checks |