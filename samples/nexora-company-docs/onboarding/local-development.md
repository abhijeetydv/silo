---
document_id: DOC-007
title: Local Development Environment
version: 1.2
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: onboarding
status: active
---

# Local Development Environment

## Purpose

This document describes how to run the Nexora Cloud microservices stack locally using Docker Compose. It covers service startup, configuration, database initialization, and debugging individual services.

## Overview

The local development environment mirrors production as closely as possible while remaining operable on a developer workstation. All services run in Docker containers orchestrated by Docker Compose. Each service connects to shared PostgreSQL, Redis, and Kafka instances.

## Directory Layout

```
docker/
├── compose.yaml
├── postgres/
│   └── init/
│       └── 01-create-schemas.sql
├── redis/
│   └── redis.conf
└── kafka/
    └── kafka.properties
```

## Prerequisites

- Docker Engine 24.x or Docker Desktop 4.x
- Docker Compose v2
- At least 8 GB of RAM allocated to Docker
- Java 21 (for running services outside containers)
- Maven 3.9.x
- `jq` and `curl` for testing endpoints

## Starting the Stack

From the repository root:

```bash
cd docker
docker compose up -d
```

This command builds service images (if needed) and starts all containers. First startup may take 3–5 minutes as images are built and databases initialized.

## Service Ports

| Service | Container Port | Host Port | Health Endpoint |
|---------|---------------|-----------|-----------------|
| API Gateway | 8080 | 8080 | `/actuator/health` |
| Authentication Service | 8081 | 8081 | `/actuator/health` |
| User Service | 8082 | 8082 | `/actuator/health` |
| Order Service | 8083 | 8083 | `/actuator/health` |
| Payment Service | 8084 | 8084 | `/actuator/health` |
| Subscription Service | 8085 | 8085 | `/actuator/health` |
| Notification Service | 8086 | 8086 | `/actuator/health` |
| Analytics Service | 8087 | 8087 | `/actuator/health` |
| PostgreSQL | 5432 | 5432 | — |
| Redis | 6379 | 6379 | — |
| Kafka | 9092 | 9092 | — |

## Verifying Service Health

```bash
for port in 8081 8082 8083 8084 8085 8086 8087; do
  echo "Service on port $port:"
  curl -s http://localhost:$port/actuator/health | jq -r .status
done
```

All services should return `UP`. If a service returns `DOWN` or the request fails, check the container logs:

```bash
docker compose logs -f <service-name>
```

## Database Initialization

On first startup, Flyway migrations run automatically against the PostgreSQL container. The `docker/postgres/init/01-create-schemas.sql` file creates per-service schemas:

```sql
CREATE SCHEMA IF NOT EXISTS auth_schema;
CREATE SCHEMA IF NOT EXISTS user_schema;
CREATE SCHEMA IF NOT EXISTS order_schema;
CREATE SCHEMA IF NOT EXISTS payment_schema;
CREATE SCHEMA IF NOT EXISTS subscription_schema;
CREATE SCHEMA IF NOT EXISTS notification_schema;
CREATE SCHEMA IF NOT EXISTS analytics_schema;
```

Each Spring Boot service configures Hibernate to use its schema as the default:

```yaml
# application.yml (example, service-specific)
spring:
  datasource:
    url: jdbc:postgresql://localhost:5432/nexora_dev
    username: nexora_dev
    password: nexora_dev_password
  jpa:
    properties:
      hibernate:
        default_schema: order_schema
```

> **Note:** The password above is a fictional example for local development only. Never use this in production.

## Running Individual Services Outside Docker

For iterative development, you may run a single service locally while depending on shared infrastructure from Docker Compose:

```bash
# Start infrastructure only
cd docker
docker compose up -d postgres redis kafka

# Run the Order Service locally
cd ../services/order-service
mvn spring-boot:run
```

The service reads `application-local.yml` for local overrides, pointing PostgreSQL, Redis, and Kafka to `localhost`.

## Kafka Topic Management

Local Kafka topics are created automatically by services on startup. To inspect topics:

```bash
docker compose exec kafka kafka-topics.sh --bootstrap-server localhost:9092 --list
```

To view messages on a topic (for debugging):

```bash
docker compose exec kafka kafka-console-consumer.sh \
  --bootstrap-server localhost:9092 \
  --topic order.created \
  --from-beginning \
  --timeout-ms 5000
```

## Redis Cache Inspection

```bash
docker compose exec redis redis-cli keys "nexora:*"
```

Common cache key patterns:
- `nexora:user:profile:<userId>` — TTL 300 seconds
- `nexora:tenant:config:<tenantId>` — TTL 600 seconds
- `nexora:order:<orderId>` — TTL 120 seconds

## Logs

All services emit structured JSON logs to stdout. View logs for a specific service:

```bash
docker compose logs -f order-service --tail=100
```

Example log line:

```json
{
  "timestamp": "2026-12-24T10:30:00.123Z",
  "level": "INFO",
  "service": "order-service",
  "traceId": "abc123def456",
  "spanId": "span789",
  "message": "Order created",
  "tenantId": "tenant_1001",
  "orderId": "ord_50023"
}
```

## Stopping and Cleaning Up

```bash
# Stop all containers
docker compose down

# Stop and remove volumes (destroys local database data)
docker compose down -v
```

> **Warning:** `docker compose down -v` deletes all local PostgreSQL data. Only run this if you intend to reset your local database.

## Troubleshooting

| Problem | Symptom | Resolution |
|---------|---------|------------|
| Containers crash on startup | `Exit 1` or `Exit 137` | Increase Docker memory limit to 8 GB |
| Database connection refused | Service logs show `Connection refused` | Wait for PostgreSQL to be healthy; check `docker compose ps` |
| Kafka consumer lag | Messages not consumed | Verify Kafka is reachable on port 9092 |
| Flyway migration fails | `Validate failed: detected applied migration not resolved locally` | Check migration version consistency; do not modify applied migrations |
| Port already in use | Bind failed for port 8080 | Stop conflicting process or change host port in `compose.yaml` |

## Related Documents

- `onboarding/getting-started.md` — Getting started guide
- `onboarding/repository-structure.md` — Repository layout
- `architecture/system-overview.md` — System architecture
- `database/migration-guidelines.md` — Flyway migration guidelines
- `devops/development-environment.md` — (alias) Development environment details

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-15 | Platform Engineering | Initial local dev setup |
| 1.1 | 2026-11-10 | Platform Engineering | Added Kafka and Redis inspection |
| 1.2 | 2026-12-24 | Platform Engineering | Added service ports table and troubleshooting |