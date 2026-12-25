---
document_id: DOC-006
title: Getting Started with Nexora Cloud
version: 1.1
last_updated: 2026-12-24
owner: Engineering Management
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: onboarding
status: active
---

# Getting Started with Nexora Cloud

## Purpose

This document guides new engineers through their first days at Nexora Technologies. It covers account setup, repository access, development environment prerequisites, and the first contribution workflow.

## Scope

Intended for new hires, interns, and transferring engineers. Covers access provisioning, local development setup, and the end-to-end flow of making a small change and deploying it to the dev environment.

## Prerequisites

Before your first day, ensure you have:

- A GitHub account with access to the `nexora-technologies` organization.
- Java 21 JDK installed (Eclipse Temurin or OpenJDK 21).
- Apache Maven 3.9.x installed.
- Docker Desktop or Docker Engine installed.
- Node.js 20.x and npm for frontend development.
- Access to the Nexora AWS IAM role `nexora-developer` (requested via IT).
- Access to the internal Confluence/wiki (optional, for non-engineering context).

## Day 1: Access Provisioning

1. **GitHub organization access:** Your manager adds you to the `nexora-technologies` GitHub organization. You are assigned to a team corresponding to your role (e.g., `backend-engineering`, `frontend-engineering`, `platform-engineering`).

2. **Repository access:** All engineering repositories are under `github.com/nexora-technologies/`. The primary repository is `nexora-cloud`. Clone it:

   ```bash
   git clone git@github.com:nexora-technologies/nexora-cloud.git
   cd nexora-cloud
   ```

3. **AWS access:** Request the `nexora-developer` IAM role through the internal access portal. This role grants read-only access to production CloudWatch logs and deployment privileges to dev/staging.

4. **Container registry:** You will need access to the Amazon ECR registry `123456789012.dkr.ecr.ap-south-1.amazonaws.com/nexora`. Credentials are managed via AWS IAM; do not store registry passwords in files.

5. **Kafka bootstrap:** Local Kafka is run via Docker Compose. No external Kafka access is required for local development.

## Day 2: Local Development Setup

Follow `onboarding/local-development.md` for detailed instructions on running the full stack locally with Docker Compose. The short version:

```bash
# From the repository root
cd docker
docker compose up -d
```

This starts:
- PostgreSQL 16 (port 5432)
- Redis 7 (port 6379)
- Kafka 3.x (port 9092)
- All Nexora microservices (ports 8080–8087)
- API Gateway (port 8080)

Verify the stack is healthy:

```bash
curl -s http://localhost:8080/actuator/health | jq .
```

Expected response (abbreviated):

```json
{
  "status": "UP",
  "components": {
    "db": { "status": "UP" },
    "redis": { "status": "UP" },
    "kafka": { "status": "UP" }
  }
}
```

## Day 3: First Contribution

1. Create a feature branch:

   ```bash
   git checkout -b feat/NEX-101-update-readme
   ```

2. Make a small, safe change (e.g., fix a typo in documentation, add a comment).

3. Commit and push:

   ```bash
   git add .
   git commit -m "NEX-101: update getting started docs"
   git push origin feat/NEX-101-update-readme
   ```

4. Open a pull request against `main` following `onboarding/pull-request-guidelines.md`.

5. Request review from your assigned mentor or team lead.

## Your First Week Checklist

- [ ] Read `company/company-overview.md` and `company/engineering-organization.md`.
- [ ] Read `architecture/system-overview.md`.
- [ ] Run the local development stack successfully.
- [ ] Read `onboarding/coding-guidelines.md`.
- [ ] Read `onboarding/pull-request-guidelines.md`.
- [ ] Make and merge your first pull request.
- [ ] Join the `#engineering` Slack channel and `#oncall-backend` rotation.
- [ ] Complete security onboarding with Security Engineering (JWT, RBAC, secrets).
- [ ] Deploy a trivial change to the dev environment via GitHub Actions.

## Common Issues for New Engineers

| Issue | Likely Cause | Resolution |
|-------|--------------|------------|
| `git clone` fails with permission denied | SSH key not added to GitHub | Add your public SSH key to GitHub account settings |
| Docker Compose fails to start Kafka | Port 9092 already in use | Stop any local Kafka/ZooKeeper processes |
| `mvn compile` fails | Java version not 21 | Set `JAVA_HOME` to JDK 21 |
| `curl localhost:8080/actuator/health` returns connection refused | Services not started | Run `docker compose up -d` and wait ~60 seconds |

## Related Documents

- `onboarding/local-development.md` — Detailed local development setup
- `onboarding/repository-structure.md` — Repository layout and module organization
- `onboarding/coding-guidelines.md` — Java and frontend coding standards
- `onboarding/pull-request-guidelines.md` — Pull request workflow
- `architecture/system-overview.md` — High-level system architecture
- `company/engineering-organization.md` — Team responsibilities

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-10 | Engineering Management | Initial getting started guide |
| 1.1 | 2026-12-24 | Engineering Management | Added first week checklist and common issues |