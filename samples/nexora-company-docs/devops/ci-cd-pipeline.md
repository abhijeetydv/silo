---
document_id: DOC-035
title: CI/CD Pipeline
version: 1.2
last_updated: 2026-12-24
owner: Platform / Infrastructure Engineering
classification: CONFIDENTIAL
allowed_roles:
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: devops
status: active
---

# CI/CD Pipeline

## Purpose

Describe the Nexora Cloud CI/CD pipeline, including build, test, security scan, Docker image creation, and deployment to dev/staging/production. This document is CONFIDENTIAL and restricted to BACKEND and ADMIN roles.

## Pipeline Overview

All pipelines are defined in `.github/workflows/` and triggered by GitHub events.

| Workflow | File | Trigger | Purpose |
|----------|------|---------|---------|
| CI | `.github/workflows/ci.yml` | Push/PR to `main` | Build, test, static analysis, security scan |
| CD | `.github/workflows/cd.yml` | Push to `main`, release tag | Build image, deploy to dev/staging/prod |
| Security Scan | `.github/workflows/security-scan.yml` | Daily + on PR | Dependency scan, container scan, SAST |

## Environments

| Environment | Purpose | Deploy Trigger | Approval |
|-------------|---------|----------------|----------|
| dev | Developer integration | Automatic on merge to `main` | None |
| staging | Pre-production validation | Manual promotion from dev | Tech lead |
| production | Live customer traffic | Manual promotion from staging | Engineering manager |

## CI Pipeline (`.github/workflows/ci.yml`)

### Stages

1. **Checkout** — Fetch repository and submodules.
2. **Set up Java** — Install JDK 21.
3. **Cache Maven dependencies** — Restore `~/.m2/repository`.
4. **Build** — `./mvnw compile`
5. **Unit tests** — `./mvnw test`
6. **Integration tests** — `./mvnw verify -Pintegration-test` (uses Testcontainers for PostgreSQL/Kafka)
7. **Static analysis** — Checkstyle, SpotBugs (Java); ESLint, Prettier (TypeScript)
8. **Frontend build** — `npm run build`, `npm run typecheck`
9. **Docker build (dry run)** — Build images without pushing
10. **Security scan** — Dependency-check, Snyk (example tool names)

### Failure Conditions

- Any test failure → CI fails.
- New high-severity static analysis finding → CI fails.
- Frontend type error → CI fails.

### Required Secrets (GitHub)

| Secret | Description | Example (fictional) |
|--------|-------------|---------------------|
| `AWS_ACCESS_KEY_ID` | CI AWS access key | `AKIA...` |
| `AWS_SECRET_ACCESS_KEY` | CI AWS secret key | (stored in GitHub Secrets) |
| `SONAR_TOKEN` | SonarCloud token | (stored in GitHub Secrets) |
| `CODECOV_TOKEN` | Codecov upload token | (stored in GitHub Secrets) |

> These are GitHub Actions secrets, not application secrets. They are never logged or printed.

## CD Pipeline (`.github/workflows/cd.yml`)

### Stages

1. **Build Docker images** — Multi-stage Dockerfiles per service.
2. **Run integration tests against built images** — Testcontainers.
3. **Push to Amazon ECR** — `123456789012.dkr.ecr.ap-south-1.amazonaws.com/nexora/<service>:<sha>`
4. **Deploy to dev** — Automatic via ArgoCD/GitOps (example tooling).
5. **Deploy to staging** — Manual approval gate.
6. **Deploy to production** — Manual approval gate + engineering manager approval.
7. **Run Flyway migrations** — Before deploying new service versions.
8. **Post-deploy verification** — Health checks, smoke tests.

### Image Tagging

| Tag Format | Used For |
|------------|----------|
| `<git-sha>` | Every build (immutable) |
| `latest-stable` | Production-ready image |
| `dev` | Dev environment |

### Deployment Strategy

- **Rolling update** (default): Kubernetes Deployment with `maxSurge: 1`, `maxUnavailable: 0`.
- **Readiness probe:** `/actuator/health` HTTP 200.
- **Liveness probe:** `/actuator/health/liveness` HTTP 200.
- **Startup probe:** Allows up to 60 seconds for service initialization.

### Example Deployment Step (illustrative)

```yaml
- name: Deploy to production
  run: |
    kubectl set image deployment/order-service \
      order-service=123456789012.dkr.ecr.ap-south-1.amazonaws.com/nexora/order-service:abc123def \
      -n nexora-production
    kubectl rollout status deployment/order-service -n nexora-production --timeout=300s
```

> This is an illustrative example. Actual deployment uses GitOps/ArgoCD with Helm charts.

## Security Scan Pipeline (`.github/workflows/security-scan.yml`)

Runs daily and on every PR:

- **SAST:** Source code analysis for security vulnerabilities.
- **Dependency scan:** Check for vulnerable libraries (OWASP Dependency-Check).
- **Container scan:** Scan Docker images for known vulnerabilities (Trivy, example tool).
- **Secrets scan:** Detect committed credentials (gitleaks, example tool).

## Pipeline Artifacts

| Artifact | Retention | Purpose |
|----------|-----------|---------|
| Test reports | 30 days | Failure diagnosis |
| Code coverage | 30 days | Coverage trend |
| Docker images | 90 days | Rollback capability |
| Build logs | 30 days | Debugging |

## Rollback in CI/CD

If a deployment causes issues:
1. Trigger a rollback via GitHub Actions workflow_dispatch.
2. Or revert the Helm chart image tag to the previous stable version.
3. Flyway migrations are NOT automatically rolled back; use forward fix or restore from backup (see `devops/rollback-procedures.md`).

## Related Documents

- `devops/deployment-procedures.md` — Deployment procedures
- `devops/rollback-procedures.md` — Rollback procedures
- `onboarding/pull-request-guidelines.md` — PR workflow
- `company/engineering-processes.md` — SDLC

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Platform Engineering | Initial CI/CD pipeline |
| 1.1 | 2026-11-20 | Platform Engineering | Added security scan and deployment strategy |
| 1.2 | 2026-12-24 | Platform Engineering | Added image tagging and rollback notes |