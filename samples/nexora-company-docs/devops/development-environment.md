---
document_id: DOC-034
title: Development Environment Setup
version: 1.1
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: devops
status: active
---

# Development Environment Setup

## Purpose

Describe how to set up and maintain a local development environment for Nexora Cloud. Covers tool installation, IDE configuration, Docker Compose stack, and running services locally. This document overlaps with `onboarding/local-development.md` but focuses on day-to-day developer workflow.

## Required Tools

| Tool | Version | Purpose |
|------|---------|---------|
| Java | 21 JDK (Temurin/OpenJDK) | Backend development |
| Maven | 3.9.x | Build and dependency management |
| Docker | 24.x or Docker Desktop 4.x | Container runtime |
| Docker Compose | v2 | Multi-container local stack |
| Node.js | 20.x | Frontend development |
| npm | 10.x | Frontend package manager |
| Git | 2.40+ | Version control |
| jq | 1.7+ | JSON processing in shell |
| kubectl | 1.29+ | Kubernetes interaction |
| AWS CLI | 2.x | AWS access (optional, for dev/staging) |

## IDE Configuration

### IntelliJ IDEA (recommended)

- Import the project as a Maven project.
- Enable annotation processing (for Lombok, if used).
- Set Java compiler version to 21.
- Install Checkstyle and SpotBugs plugins.
- Configure Spring Boot devtools for hot reload.

### VS Code (frontend)

- Install TypeScript, ESLint, Prettier extensions.
- Configure `typescript.tsdk` to the local `node_modules/typescript/lib`.
- Use the recommended workspace settings in `.vscode/`.

## Environment Variables

Create a `.env` file in the repository root (not committed to Git):

```bash
# Database
DB_HOST=localhost
DB_PORT=5432
DB_NAME=nexora_dev
DB_USERNAME=nexora_dev
DB_PASSWORD=nexora_dev_password  # local only, never production

# Redis
REDIS_HOST=localhost
REDIS_PORT=6379

# Kafka
KAFKA_BOOTSTRAP_SERVERS=localhost:9092

# JWT (local development only)
JWT_PUBLIC_KEY=MIIBIjANBgkqhki...  # placeholder example only
JWT_ISSUER=https://auth.nexora.example.com
JWT_AUDIENCE=nexora-cloud

# Service ports
API_GATEWAY_PORT=8080
AUTH_SERVICE_PORT=8081
USER_SERVICE_PORT=8082
ORDER_SERVICE_PORT=8083
PAYMENT_SERVICE_PORT=8084
SUBSCRIPTION_SERVICE_PORT=8085
NOTIFICATION_SERVICE_PORT=8086
ANALYTICS_SERVICE_PORT=8087
```

> All values above are fictional local-development placeholders. Do not use production credentials.

## Running the Stack

1. Clone the repository:

```bash
git clone git@github.com:nexora-technologies/nexora-cloud.git
cd nexora-cloud
```

2. Start infrastructure (PostgreSQL, Redis, Kafka):

```bash
cd docker
docker compose up -d postgres redis kafka
```

3. Wait for infrastructure to be ready (~30 seconds):

```bash
docker compose ps
```

4. Build all services:

```bash
cd ..
./mvnw clean install -DskipTests
```

5. Start all services via Docker Compose:

```bash
cd docker
docker compose up -d
```

Or run an individual service locally:

```bash
cd ../services/order-service
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
```

## Verifying the Environment

```bash
# Check API Gateway health
curl -s http://localhost:8080/actuator/health | jq .

# Check all services
for port in 8081 8082 8083 8084 8085 8086 8087; do
  echo -n "Port $port: "
  curl -s http://localhost:$port/actuator/health | jq -r .status
done
```

All services should return `{"status":"UP"}`.

## Frontend Development

```bash
cd frontend
npm install
npm run dev   # starts Vite dev server on http://localhost:5173
```

The frontend connects to `http://localhost:8080` (API Gateway) by default. Configure `VITE_API_BASE_URL` in `.env` if needed.

## Common Commands

```bash
# Rebuild and restart a single service
docker compose build order-service
docker compose up -d order-service

# View logs
docker compose logs -f order-service

# Execute SQL in local PostgreSQL
docker compose exec postgres psql -U nexora_dev -d nexora_dev

# List Kafka topics
docker compose exec kafka kafka-topics.sh --bootstrap-server localhost:9092 --list

# Reset everything (destroys local data)
docker compose down -v
docker compose up -d
```

## Troubleshooting

| Problem | Resolution |
|---------|------------|
| Port 5432 already in use | Stop local PostgreSQL or change host port in `compose.yaml` |
| `mvn compile` fails | Ensure `JAVA_HOME` points to JDK 21 |
| Services won't start | Wait for PostgreSQL/Redis/Kafka to be healthy first |
| Kafka consumer lag locally | Restart Kafka container: `docker compose restart kafka` |
| Frontend can't reach API | Verify `VITE_API_BASE_URL` and CORS settings |

## Related Documents

- `onboarding/local-development.md` — Local development (onboarding-focused)
- `onboarding/repository-structure.md` — Repository layout
- `architecture/system-overview.md` — System architecture

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Platform Engineering | Initial dev environment setup |
| 1.1 | 2026-12-24 | Platform Engineering | Added environment variables and common commands |