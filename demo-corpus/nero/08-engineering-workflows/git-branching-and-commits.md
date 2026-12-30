---
title: "Git Branching and Commits"
document_id: "NERO-08-002"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Git Branching and Commits

## Purpose and Audience

This document describes Nero's git conventions for Silo: branching model, commit style, and protected branches.

**Audience:** Engineers contributing to Silo.

**Access role:** ENGINEERING. Version-control process.

**Note:** Branching conventions are Nero's fictional organizational procedures. The repository does not enforce them technically (no branch-protection or CI configuration is present).

## Branching Model

- `main` is the production branch. Direct pushes to `main` are discouraged; changes come through pull requests.
- Feature branches: `feature/<ticket>-<short-description>`, e.g., `feature/SILO-123-chat-streaming`.
- Bugfix branches: `fix/<ticket>-<short-description>`.
- Release branches: `release/v<version>`.

## Commit Style

Commits follow a conventional-commit style:

```
type(scope): subject

<body>

<footer>
```

Types: `feat`, `fix`, `docs`, `refactor`, `test`, `chore`.

Example:

```
feat(chat): add SSE streaming endpoint

Add POST /api/chat/stream returning text/event-stream with a
metadata trailer for citation chunk IDs.

Closes SILO-123
```

## Sensitive Files

- `.env` is gitignored and must never be committed.
- `node_modules/`, `target/`, `dist/`, `.idea/` are gitignored.

## Related Documents

- [development-workflow.md](./development-workflow.md)
- [pull-request-process.md](./pull-request-process.md)
- [code-review-guidelines.md](./code-review-guidelines.md)

## Source Paths

- `.gitignore`
- Repository root (`.git`)

---
*End of document. Classification: ENGINEERING — git conventions. Procedural details are fictional organizational context.*