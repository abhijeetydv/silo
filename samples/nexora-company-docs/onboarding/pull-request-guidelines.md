---
document_id: DOC-010
title: Pull Request Guidelines
version: 1.1
last_updated: 2026-12-24
owner: Engineering Management
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: process
status: active
---

# Pull Request Guidelines

## Purpose

Define the pull request (PR) workflow for all changes to the `nexora-cloud` repository and the documentation repository. These guidelines ensure code quality, security review, and documentation consistency.

## Scope

Applies to all engineers (backend, frontend, platform, security, QA) and all repositories under `github.com/nexora-technologies/`.

## Branch Naming

Use the convention: `<type>/<issue-id>-<short-description>`

| Type | Description | Example |
|------|-------------|---------|
| `feat` | New feature | `feat/NEX-101-add-payment-refund` |
| `fix` | Bug fix | `fix/NEX-205-retry-kafka-consumer` |
| `docs` | Documentation only | `docs/NEX-300-update-runbook` |
| `refactor` | Code refactor | `refactor/NEX-150-extract-order-mapper` |
| `chore` | Maintenance | `chore/NEX-400-upgrade-spring-boot` |

Never push directly to `main` or `release` branches.

## PR Requirements

Every pull request must include:

1. **Summary:** Clear description of what changes and why.
2. **Related issue:** Link to the tracking issue in Jira/Linear.
3. **Changes:** Bullet list of files changed and their impact.
4. **Testing:** Unit tests added/updated, integration tests, manual verification steps.
5. **Documentation:** List of knowledge base documents updated (or "None" if not applicable).
6. **Checklist:** The standard checklist (see below).

## Required Reviews

- At least one `APPROVED` review from a senior engineer on the owning team.
- For security-sensitive changes (auth, JWT, RBAC, secrets), a Security Engineering review is required.
- For database schema changes, a Database Administration review is required.
- For infrastructure changes, a Platform / Infrastructure Engineering review is required.

Reviewers check for:
- Tenant isolation enforcement.
- Idempotency keys on state-changing endpoints.
- Consistent error response format.
- Correlation ID propagation.
- OpenTelemetry instrumentation.
- No hardcoded secrets or credentials.

## CI Checks

GitHub Actions runs on every PR:
- Maven compile (`mvn compile`)
- Unit tests (`mvn test`)
- Integration tests (`mvn verify -Pintegration-test`)
- Static analysis (checkstyle, spotbugs, eslint)
- Frontend build and type check (`npm run build`, `npm run typecheck`)
- Docker image build (dry run)

All checks must pass before merge.

## Merge Strategy

Use **squash and merge** to keep `main` history clean. The PR title becomes the commit message.

## Documentation Updates

Any PR that changes the following must include a corresponding documentation update:

- API endpoints, schemas, or error codes → update `api/`
- Database schema or migrations → update `database/`
- Service dependencies or communication → update `architecture/`
- Security config or RBAC → update `security/`
- Deployment or rollback → update `devops/` or `incidents/`
- New service or removed service → update `company/knowledge-index.md`

Failure to update documentation is grounds for requesting changes in review.

## Draft PRs

Use draft PRs for work-in-progress. Do not request review until the PR is ready for review and CI is green.

## Example PR Description

```
## Summary
Add idempotency key support to Order Service createOrder endpoint to prevent duplicate order creation on client retry.

## Related Issue
NEX-101

## Changes
- `services/order-service/src/main/java/.../OrderController.java`: Added Idempotency-Key header handling
- `services/order-service/src/main/java/.../IdempotencyRepository.java`: New repository for idempotency keys
- `services/order-service/src/main/resources/db/migration/V12__add_idempotency_keys.sql`: New Flyway migration
- `api/order-api.md`: Documented Idempotency-Key header and idempotency behavior

## Testing
- Unit tests for idempotency repository (passing)
- Integration test for duplicate request handling (passing)
- Manual verification via curl with same idempotency key twice

## Documentation
- api/order-api.md

## Checklist
- [x] Tenant isolation verified
- [x] Idempotency keys added where required
- [x] Error format follows convention
- [x] Correlation IDs propagated
- [x] Documentation updated
```

## Reverting Changes

If a merged change causes a production incident, revert via a new PR that reverts the commit. Do not force-push to `main`.

## Related Documents

- `onboarding/coding-guidelines.md` — Coding standards
- `company/engineering-processes.md` — SDLC and release management
- `company/knowledge-index.md` — Cross-reference index

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-20 | Engineering Management | Initial PR guidelines |
| 1.1 | 2026-12-24 | Engineering Management | Added documentation update requirement |