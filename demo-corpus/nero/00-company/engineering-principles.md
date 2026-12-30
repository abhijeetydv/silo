---
title: "Nero Engineering Principles"
document_id: "NERO-00-003"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Nero Engineering Principles

## Purpose and Audience

This document states Nero's engineering principles and how they are applied to Silo. It is intended for engineers making design, implementation, and operational decisions about Silo.

**Audience:** Nero engineers and technical leads.

**Access role:** ENGINEERING. These are shared engineering standards applicable across teams.

## Core Principles

| Principle | Meaning for Silo |
|---|---|
| Verify against implementation | Document behavior is described from the actual source code, migrations, and tests—not from assumptions or stale project documentation. Where existing documentation disagrees with the implementation, the implementation wins and the discrepancy is recorded. |
| Least privilege by default | Every document in this corpus has exactly one `access_role`. Access is granted through the role DAG, never through blanket admin bypasses. See [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md). |
| No marketing language | Documents avoid vague claims such as "seamless," "revolutionary," or "fully secure." Trade-offs and limitations are stated explicitly. |
| Cite sources | Every engineering claim references a source path, class name, migration, or configuration key. |
| Operate what you build | Every subsystem includes operational and failure scenarios so on-call engineers can debug without reading every source file. |
| Fail closed | Authentication and authorization failures result in denied access, not silent permissiveness. The `JwtAuthFilter` leaves the security context unauthenticated on lookup failure. |

## Application to Silo Subsystems

| Subsystem | Principle applied | Evidence |
|---|---|---|
| Authentication | Fail closed; stateless JWT; token versioning invalidates sessions on credential change | `JwtAuthFilter.java`, `JwtService.java`, `AuthService.java` |
| Authorization | Role DAG; transitive access; no admin document-visibility bypass | `RoleHierarchyService.java`, `RoleEntity.isAdmin` |
| Document ingestion | Markdown only; frontmatter `access_role` enforced; duplicate content rejected | `DocumentService.java`, `MarkdownFrontmatterParser.java` |
| RAG retrieval | Role filter applied at the vector store before context reaches the LLM | `ChatService.retrieveAuthorizedChunks()` |
| Citations | Citations verified against retrieved chunks; unverifiable claims omitted | `ChatService.buildAuthoritativeCitations()` |
| Conversations | Owner-isolated persistence; history limits enforced | `ConversationService.java`, `ConversationRepository.findByIdAndUserId` |
| Testing | Test profile refuses to connect to `silo_db` | `TestProfileDatabaseGuard.java` |

## Where Principles Meet Implementation

This corpus intentionally blends two kinds of content:

1. **Verified technical content** — class names, endpoints, schema, test behavior. These are facts checked against the repository.
2. **Fictional organizational context** — team names, ownership, escalation names, incident scenarios. These are clearly marked as fictional and must not be cited as source-code facts.

## Related Documents

- [internal-glossary.md](./internal-glossary.md) — Terminology.
- [company-overview.md](./company-overview.md) — Nero and Silo identity.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Least-privilege access model.
- [architecture-decision-records.md](../02-architecture/architecture-decision-records.md) — Recorded trade-offs.

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtAuthFilter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/security/JwtService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/AuthService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ConversationService.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/config/TestProfileDatabaseGuard.java`

---
*End of document. Classification: ENGINEERING — shared engineering standards.*