---
document_id: DOC-004
title: Engineering Processes — SDLC, Code Review, and Release Management
version: 1.1
last_updated: 2026-12-24
owner: Engineering Management
classification: INTERNAL
allowed_roles:
  - INTERN
  - BACKEND
  - ADMIN
tenant_id: nexora
document_type: company
status: active
---

# Engineering Processes — SDLC, Code Review, and Release Management

## Software Development Life Cycle

Nexora follows a trunk-based development model with feature flags for large features. The standard flow is:

1. **Issue creation:** Product or engineering creates a tracked issue with acceptance criteria.
2. **Branch creation:** Engineer creates a feature branch from `main` named `feat/<issue-id>-<short-description>`.
3. **Development:** Engineer implements changes, writes unit tests, and updates documentation if required.
4. **Pull request:** Engineer opens a pull request against `main`.
5. **Review:** At least one approving review from a senior engineer on the owning team is required.
6. **CI validation:** GitHub Actions runs build, unit tests, static analysis, and integration tests.
7. **Merge:** After approval and green CI, the branch is squash-merged into `main`.
8. **Deploy:** CD pipeline deploys to dev, then staging, then production (with approval gates).

## Code Review Guidelines

Every pull request must satisfy the following before merge:

- At least one `APPROVED` review from a senior backend/frontend engineer on the owning team.
- All CI checks pass (build, unit tests, integration tests, linting).
- No new high-severity static analysis findings.
- Documentation updated if the change affects APIs, architecture, or runbooks (see `onboarding/pull-request-guidelines.md`).
- Associated issue is linked in the PR description.

Reviewers should check for:
- Tenant isolation enforcement in new data access code.
- Idempotency keys on state-changing endpoints (Payment, Order).
- Proper error handling and correlation ID propagation.
- Consistent error response format (see `api/api-conventions.md`).
- OpenTelemetry instrumentation on new code paths.

## Release Management

### Environments

| Environment | Purpose | Deployment Trigger | Approval Required |
|-------------|---------|--------------------|-------------------|
| dev | Developer integration | Automatic on merge to `main` | No |
| staging | Pre-production validation | Manual promotion from dev | Tech lead approval |
| production | Live customer traffic | Manual promotion from staging | Engineering manager approval |

### Release Cadence

- Patch releases: As needed for critical bug fixes and security patches.
- Minor releases: Bi-weekly, scheduled.
- Major releases: Quarterly, with customer communication.

### Deployment Verification

After each deployment, the deploying engineer must verify:
- Service health endpoints return HTTP 200 (see `devops/deployment-procedures.md`).
- No new critical errors in CloudWatch logs.
- Prometheus error rate remains below baseline.
- Key business flows (order creation, payment) succeed in a smoke test.

## Documentation Requirements

Any change that modifies the following must include a documentation update in the same pull request:

- API endpoints, request/response schemas, or error codes (`api/`).
- Database schema or migrations (`database/`).
- Service dependencies or communication patterns (`architecture/`).
- Security configuration or RBAC policies (`security/`).
- Deployment or rollback procedures (`devops/`, `incidents/`).

## Pull Request Template

All pull requests use the standard template:

```
## Summary
Brief description of the change.

## Related Issue
Links to the tracking issue.

## Changes
- Bullet list of changes.

## Testing
- Unit tests added/updated.
- Integration tests added/updated.
- Manual verification steps.

## Documentation
- Documents updated (or "None" if not applicable).

## Checklist
- [ ] Tenant isolation verified
- [ ] Idempotency keys added where required
- [ ] Error format follows convention
- [ ] Correlation IDs propagated
- [ ] Documentation updated
```

## On-Call Rotation

Each backend service has a weekly on-call rotation managed by Backend Engineering. Platform services are owned by Platform / Infrastructure Engineering. On-call engineers respond to alerts from CloudWatch and PagerDuty (example tooling).

During business hours (IST 09:30–18:30), the primary on-call engineer handles incidents. Outside business hours, the secondary on-call engineer is responsible.

## Revision History

| Version | Date | Author | Description |
|---------|------|--------|-------------|
| 1.0 | 2026-10-01 | Engineering Management | Initial SDLC and release process |
| 1.1 | 2026-12-24 | Engineering Management | Added PR template, documentation requirements, on-call details |

## Related Documents

- `onboarding/pull-request-guidelines.md` — Detailed pull request process
- `onboarding/coding-guidelines.md` — Coding standards
- `devops/ci-cd-pipeline.md` — CI/CD pipeline details
- `devops/deployment-procedures.md` — Deployment steps
- `incidents/escalation-policy.md` — Escalation contacts