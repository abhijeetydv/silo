---
title: "Architecture Decision Records Index"
document_id: "NERO-02-013"
access_role: "ENGINEERING"
tenant_id: "nero"
---

# Architecture Decision Records Index

## Purpose and Audience

This document indexes Silo's Architecture Decision Records (ADRs). ADRs record significant design decisions, their context, and consequences.

**Audience:** Engineers and technical leads making or reviewing design decisions.

**Access role:** ENGINEERING. Cross-team engineering decisions.

## ADR Convention

Each ADR file in `11-decisions-and-incidents/`:
- States whether the decision is **verified** (reflected in the implementation) or **reconstructed** (an explanation inferred from the implementation, not a historical record).
- Records context, decision, consequences, and alternatives considered.
- Is linked from relevant subsystem documents.

## ADR Inventory

| ADR | Title | Status | Verified? | Summary |
|---|---|---|---|---|
| ADR-001 | Dynamic Role Hierarchy | `11-decisions-and-incidents/adr-001-dynamic-role-hierarchy.md` | Reconstructed | Role-based access is a persistent DAG rather than a hard-coded enum. |
| ADR-002 | Markdown-Only Ingestion | `11-decisions-and-incidents/adr-002-markdown-only-ingestion.md` | Verified | Implementation accepts `.md` only; PRD's PDF/inline-tag claims are not implemented. |
| ADR-003 | Document Access Enforcement | `11-decisions-and-incidents/adr-003-document-access-enforcement.md` | Verified | Role filtering applied at vector retrieval time; citation inspection re-checked. |
| ADR-004 | Streaming Chat | `11-decisions-and-incidents/adr-004-streaming-chat.md` | Verified | SSE via `SseEmitter` at `/api/chat/stream` with metadata-trailer citations. |
| ADR-005 | Persistent Conversations | `11-decisions-and-incidents/adr-005-persistent-conversations.md` | Verified | Owner-isolated conversations and messages in PostgreSQL. |
| ADR-006 | Temporary Password Lifecycle | `11-decisions-and-incidents/adr-006-temporary-password-lifecycle.md` | Verified | 48-hour TTL, must-change-on-login, token version invalidation. |

## Verified vs Reconstructed

- **Verified ADRs** describe decisions directly supported by source code, migrations, or tests.
- **Reconstructed ADRs** explain the rationale behind an implementation pattern based on code inspection; they are the engineering team's best reconstruction of intent, not a historical record of a decision meeting.

Where existing project documentation (`docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md`) describes a different decision than what was implemented (e.g., PDF support, inline role tags, self-registration, no streaming), the implementation is authoritative and the discrepancy is recorded in the relevant ADR and in [product-limitations.md](../01-product/product-limitations.md).

## Related Documents

- [adr-001-dynamic-role-hierarchy.md](../11-decisions-and-incidents/adr-001-dynamic-role-hierarchy.md)
- [adr-002-markdown-only-ingestion.md](../11-decisions-and-incidents/adr-002-markdown-only-ingestion.md)
- [adr-003-document-access-enforcement.md](../11-decisions-and-incidents/adr-003-document-access-enforcement.md)
- [adr-004-streaming-chat.md](../11-decisions-and-incidents/adr-004-streaming-chat.md)
- [adr-005-persistent-conversations.md](../11-decisions-and-incidents/adr-005-persistent-conversations.md)
- [adr-006-temporary-password-lifecycle.md](../11-decisions-and-incidents/adr-006-temporary-password-lifecycle.md)
- [known-issues.md](../11-decisions-and-incidents/known-issues.md)

## Source Paths

No source code directly defines ADRs; they are documentation artifacts in this corpus. Implementation evidence is cited within each ADR.

---
*End of document. Classification: ENGINEERING — decision records index.*