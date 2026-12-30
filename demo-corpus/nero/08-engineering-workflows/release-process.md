---
title: "Release Process"
document_id: "NERO-08-007"
access_role: "DEVOPS"
tenant_id: "nero"
---

# Release Process

## Purpose and Audience

This document describes Nero's release process for Silo.

**Audience:** Release engineers and DevOps.

**Access role:** DEVOPS. Release process.

**Note:** The release process (versioning, release branches, deployment steps) is Nero's fictional organizational procedure. The repository has no release tooling, CI/CD pipeline, or version tags enforced.

## Proposed Process

1. Create a release branch `release/v<version>` from `main`.
2. Update version identifiers if used.
3. Run the full test suite (`./mvnw test`).
4. Security review for authentication/authorization changes.
5. Deploy backend and frontend to the target environment.
6. Verify: backend startup, Flyway migrations, chat smoke test, document upload/download.
7. Tag `v<version>` and merge the release branch back to `main`.

## Rollback

Rollback is manual: redeploy the previous backend/frontend version. Database migrations are forward-only (`clean-disabled=true`); there is no automated migration rollback.

## Related Documents

- [development-workflow.md](./development-workflow.md)
- [pull-request-process.md](./pull-request-process.md)
- [database-migration-workflow.md](./database-migration-workflow.md)
- [production-operations.md](../07-infrastructure/production-operations.md)

## Source Paths

None — release process is a procedural document.

---
*End of document. Classification: DEVOPS — release process. Procedural details are fictional organizational context.*