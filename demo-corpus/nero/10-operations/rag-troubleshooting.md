---
title: "RAG Troubleshooting"
document_id: "NERO-10-006"
access_role: "BACKEND"
tenant_id: "nero"
---

# RAG Troubleshooting

## Purpose and Audience

This document describes how to troubleshoot RAG question-answering issues.

**Audience:** Backend engineers and support engineers.

**Access role:** BACKEND. RAG troubleshooting.

## Insufficient Context Answers

| Symptom | Likely cause | Action |
|---|---|---|
| "I don't have enough information..." | No authorized chunks above threshold | Check documents exist for the topic; check role access; lower threshold (config) |
| Same for all questions | Retrieval returning nothing | Check `silo.rag.similarity-threshold` (0.50), `top-k` (8), embeddings, vector index |

## Wrong or Missing Citations

| Symptom | Likely cause | Action |
|---|---|---|
| Citation dropped | LLM cited a chunk not retrieved | Normal; unverifiable citations are dropped |
| Citation 403 on click | Caller lacks role for chunk | Check `canAccess` |
| Empty citations | Insufficient context outcome | Expected when no evidence |

## Cross-Role Leakage (Suspected)

| Symptom | Likely cause | Action |
|---|---|---|
| INTERN sees ADMIN content | Role metadata mislabeled on chunks at ingestion | Check `role` metadata in `vector_store`; re-ingest with correct `access_role` |

## Embedding / LLM Issues

| Symptom | Likely cause | Action |
|---|---|---|
| Chat fails silently | Gemini API key missing or invalid | Check `GEMINI_API_KEY`; check backend logs |
| Rate limiting (429) on ingestion | Embedding API rate limit | Back off; maintenance runner retries with 65s delay |

## Configuration

| Property | Default | Effect |
|---|---|---|
| `silo.rag.similarity-threshold` | 0.50 | Higher = fewer results |
| `silo.rag.top-k` | 8 | Max chunks |

## Related Documents

- [rag-architecture.md](../02-architecture/rag-architecture.md)
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md)
- [document-access-enforcement.md](../06-security/document-access-enforcement.md)

## Source Paths

- `silo-backend/src/main/java/com/abhijeetydv/silobackend/service/ChatService.java`
- `silo-backend/src/main/java/com/abhijeetydv/silobackend/config/AiConfig.java`
- `silo-backend/src/main/resources/application.properties`

---
*End of document. Classification: BACKEND — RAG troubleshooting.*