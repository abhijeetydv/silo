---
title: "ADR-002: Markdown-Only Ingestion"
document_id: "NERO-11-002"
access_role: "BACKEND"
tenant_id: "nero"
---

# ADR-002: Markdown-Only Ingestion

## Status

**Verified.** The implementation accepts `.md` files only, as enforced by `DocumentService.upload`.

## Context

Existing project documentation (`docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md`) describes PDF ingestion and inline `<!-- role: -->` section tagging. The implemented system does neither.

## Decision

Silo ingests Markdown (`.md`) files only. Each document has a single effective access role, set either by YAML frontmatter `access_role` or by an upload `defaultRole` parameter. There is no per-section tagging and no PDF support.

## Rationale

- Simplicity: one role per document avoids the complexity of merging sections with different roles.
- Frontmatter `access_role` is validated against the live role table, preventing mislabeled documents.
- PDF extraction would add a dependency and a chunking strategy not yet required.

## Consequences

- Users cannot upload PDF, HTML, or Word documents.
- A document cannot mix public and restricted sections; split content into separate documents instead.
- The existing PRD/TRD descriptions of PDF and inline tags are inaccurate relative to the implementation.

## Related Documents

- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md)
- [document-api.md](../03-backend/document-api.md)
- [product-limitations.md](../01-product/product-limitations.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownFrontmatterParser.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownRoleSplitter.java`
- `docs/PRD.md`, `docs/TRD.md`, `docs/ROADMAP.md` (contain inaccurate claims)

---
*End of document. Classification: BACKEND — ADR. Verified against implementation.*