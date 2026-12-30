---
title: "Pull Request Process"
document_id: "NERO-08-004"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Pull Request Process

## Purpose and Audience

This document describes Nero's pull request process for Silo.

**Audience:** Engineers opening and reviewing pull requests.

**Access role:** ENGINEERING. Pull request process.

**Note:** The PR process (approvers, checks, merge rules) is Nero's fictional organizational procedure. The repository has no CI configuration or branch-protection rules.

## Process

1. Create a feature branch from `main`.
2. Implement changes and add/update tests.
3. Run `./mvnw test` (backend) and frontend build/lint.
4. Open a pull request against `main`.
5. Request review from at least one engineer from the owning team and, for security-sensitive changes, a security engineer.
6. Address review comments.
7. Squash and merge after approval.

## Security-Sensitive Changes

Changes to authentication, authorization, role hierarchy, document access, or the RAG pipeline require security review before merge.

## Related Documents

- [development-workflow.md](./development-workflow.md)
- [code-review-guidelines.md](./code-review-guidelines.md)
- [git-branching-and-commits.md](./git-branching-and-commits.md)

## Source Paths

None — pull request process is a procedural document.

---
*End of document. Classification: ENGINEERING — pull request process. Procedural details are fictional organizational context.*