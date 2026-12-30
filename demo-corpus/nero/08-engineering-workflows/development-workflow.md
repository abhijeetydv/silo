---
title: "Development Workflow"
document_id: "NERO-08-001"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Development Workflow

## Purpose and Audience

This document describes the standard development workflow for Silo: local setup, making changes, testing, and review.

**Audience:** Engineers contributing to Silo.

**Access role:** ENGINEERING. Cross-team engineering process.

**Note:** The workflow steps involving branches, pull requests, and CI are Nero's fictional organizational procedures. The repository itself does not contain CI configuration or branch-protection rules.

## Typical Workflow

1. **Set up the local environment.** Follow [local-development-environment.md](../07-infrastructure/local-development-environment.md) to start PostgreSQL, configure `.env`, and run the backend and frontend.
2. **Create a branch.** See [git-branching-and-commits.md](./git-branching-and-commits.md).
3. **Make changes.** Backend changes under `silo-backend/src/main/java/...` or `db/migration/`; frontend under `silo-frontend/src/...`.
4. **Run tests.** `./mvnw test` in `silo-backend/`; frontend lint/build per package.json scripts.
5. **Verify against a real database.** Integration tests use `silo_test_db`; the `TestProfileDatabaseGuard` prevents tests from touching `silo_db`.
6. **Open a pull request.** See [pull-request-process.md](./pull-request-process.md).
7. **Review and merge.** See [code-review-guidelines.md](./code-review-guidelines.md).

## Database Changes

Schema changes are made only through Flyway migrations (`V<N>__description.sql`). Never edit an applied migration. See [database-migration-workflow.md](./database-migration-workflow.md).

## Documentation Changes

Changes to this documentation corpus go through the same review process. Each Markdown document must have valid frontmatter with exactly one `access_role` from the nine-role taxonomy.

## Related Documents

- [git-branching-and-commits.md](./git-branching-and-commits.md)
- [code-review-guidelines.md](./code-review-guidelines.md)
- [pull-request-process.md](./pull-request-process.md)
- [testing-guidelines.md](./testing-guidelines.md)
- [database-migration-workflow.md](./database-migration-workflow.md)
- [local-development-environment.md](../07-infrastructure/local-development-environment.md)
- [debugging-workflow.md](./debugging-workflow.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/` — backend source
- `silo-backend/src/main/resources/db/migration/` — Flyway migrations
- `silo-frontend/src/` — frontend source
- `demo-corpus/nero/` — this documentation corpus

---
*End of document. Classification: ENGINEERING — development workflow. Procedural details are fictional organizational context.*