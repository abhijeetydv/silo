---
title: "Document Ingestion Troubleshooting"
document_id: "NERO-10-005"
access_role: "BACKEND"
tenant_id: "nero"
---

# Document Ingestion Troubleshooting

## Purpose and Audience

This document describes how to troubleshoot document upload and ingestion failures.

**Audience:** Backend engineers and support engineers.

**Access role:** BACKEND. Ingestion troubleshooting.

## Upload Failures

| Symptom | Likely cause | Action |
|---|---|---|
| 400 "Only .md files are supported" | File not `.md` | Upload a Markdown file |
| 400 "Unclosed YAML frontmatter" | Missing `---` closing delimiter | Fix frontmatter delimiters |
| 400 "YAML allowed_roles is not supported" | Used `allowed_roles` | Use `access_role` instead |
| 400 "Unknown role: X" | Role not in database | Create the role or use an existing one |
| 409 "Role is inactive: X" | Role inactive | Activate the role or choose an active one |
| 400 "defaultRole is required..." | No frontmatter role and no param | Provide `defaultRole` or add frontmatter `access_role` |
| 400 "Document produced zero indexable chunks" | No content after exclusions | Add body content (excluded sections: revision history, related documents) |
| 409 "Document with identical content already exists" | SHA-256 duplicate | The content already exists under another filename |

## Document Not Appearing in Knowledge Base

| Symptom | Likely cause | Action |
|---|---|---|
| Document uploaded but not listed | Caller's role cannot reach document's role | Check `RoleHierarchyService.getAccessibleRoleNames` |
| Document missing after user deleted | `uploaded_by` set NULL | Document remains; only uploader reference removed |

## Chunk Inspection Fails

| Symptom | Likely cause | Action |
|---|---|---|
| 403 on `/api/docs/chunks/{id}` | Caller role cannot access chunk's role | Check role DAG access |
| 404 "Chunk not found" | Chunk deleted or wrong ID | Re-upload the document |

## Backend Logs

Enable SQL logging (`spring.jpa.show-sql=true`) to see ingestion queries. Check for `DataIntegrityViolationException` on `content_hash`.

## Related Documents

- [document-ingestion-pipeline.md](../02-architecture/document-ingestion-pipeline.md)
- [document-api.md](../03-backend/document-api.md)
- [document-access-enforcement.md](../06-security/document-access-enforcement.md)
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/DocumentService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownFrontmatterParser.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/MarkdownRoleSplitter.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/RoleHierarchyService.java`
- `silo-frontend/src/components/DocsPanel.jsx`

---
*End of document. Classification: BACKEND — ingestion troubleshooting.*