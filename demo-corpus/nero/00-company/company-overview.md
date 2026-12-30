---
title: "Nero Company Overview"
document_id: "NERO-00-001"
access_role: "INTERN"
tenant_id: "nero"
---

# Nero Company Overview

## Purpose and Audience

This document introduces Nero, the fictional technology company that develops and operates Silo. It is intended for new employees, interns, and anyone joining Nero who needs a baseline understanding of the company, its internal products, and how Silo fits into the engineering environment.

**Audience:** All Nero employees, especially new hires and interns completing onboarding.

**Access role:** INTERN. This document contains no implementation secrets and is safe for general distribution.

## Company Identity

- **Company:** Nero
- **Internal engineering product:** Silo
- **Product purpose:** Silo is Nero's internal engineering documentation and knowledge assistant. It helps Nero employees discover, understand, and retrieve authorized engineering documentation through a role-isolated retrieval-augmented generation (RAG) interface.
- **Product users:** Nero employees with different engineering and organizational responsibilities, classified by role (see [internal-glossary.md](./internal-glossary.md) and [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md)).
- **Deployment model:** Internal-only application. Silo is not a public-facing product and is not offered to external customers.

## What Silo Is and Is Not

Silo is an internal product built and operated by Nero engineering teams. It is:

- A knowledge retrieval tool for authorized engineering documentation.
- A role-isolated system: employees can only read documents their role is permitted to access.
- A citation-backed assistant: answers cite specific document chunks so claims can be verified against source text.

Silo is **not**:

- A general-purpose chatbot.
- A customer-facing AI product.
- A replacement for human engineering judgment or official runbooks.

## Organizational Context (Fictional)

The following details describe Nero's fictional organizational context. They are provided for realism and role-isolation demonstrations. They are **not** source-code facts and are not verified by the Silo implementation.

Nero's engineering organization is divided into functional departments that correspond to the roles used by Silo's access-control model:

| Department (fictional) | Silo role | Representative responsibilities |
|---|---|---|
| Engineering Onboarding & Enablement | INTERN | New-hire onboarding, environment setup, general terminology |
| Platform Engineering | ENGINEERING | Cross-team architecture, shared standards, system design |
| Backend Platform | BACKEND | Spring Boot services, REST APIs, persistence, RAG backend |
| Frontend Platform | FRONTEND | React application, component architecture, UI workflows |
| DevOps & Site Reliability | DEVOPS | Deployment, Docker, PostgreSQL, monitoring, backup and recovery |
| Product Security | SECURITY | Authentication, JWT, authorization, threat modelling, incident response |
| Product Management | PRODUCT | Product requirements, roadmap, user workflows, limitations |
| Customer Support Engineering | SUPPORT | User-facing troubleshooting, incident escalation, operational guidance |
| Administrative Operations | ADMIN | Account lifecycle, role management, system-wide administration |

These department names are fictional conveniences used to justify role-based document access. They do not appear in the Silo source code.

## Silo's Role in Nero

Silo exists because Nero's engineering documentation was previously scattered across wikis, runbooks, and repository READMEs with inconsistent access controls. Employees could not reliably find documentation, and there was no mechanism to prevent an intern from surfacing production deployment procedures in a chat answer.

Silo addresses this by:

1. Ingesting Markdown documentation into a PostgreSQL/pgvector vector store, tagged with an access role.
2. Authenticating users with stateless JWTs carrying role and token-version claims.
3. Filtering vector retrieval at query time so that only chunks authorized for the caller's role reach the language model.
4. Returning structured citations so employees can verify answers against the exact source text.

## Related Documents

- [internal-glossary.md](./internal-glossary.md) — Nero and Silo terminology.
- [silo-product-overview.md](../01-product/silo-product-overview.md) — What Silo does and who uses it.
- [role-hierarchy-design.md](../02-architecture/role-hierarchy-design.md) — Role DAG and access inheritance.
- [security-overview.md](../06-security/security-overview.md) — Security model at a glance.

## Source Paths

No source code is referenced in this overview. Implementation-specific details live in the backend and frontend sections of this corpus.

---
*End of document. Classification: INTERN — general onboarding. Fictional organizational details are not source-code facts.*