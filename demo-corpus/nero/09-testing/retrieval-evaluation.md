---
title: "Retrieval Evaluation"
document_id: "NERO-09-007"
access_role: "BACKEND"
tenant_id: "nero"
---

# Retrieval Evaluation

## Purpose and Audience

This document describes how Silo evaluates retrieval quality: which chunks are returned for a query and whether they are relevant and authorized.

**Audience:** Backend engineers.

**Access role:** BACKEND. Retrieval evaluation detail.

## What Is Measured

- Relevance of retrieved chunks to evaluation queries.
- Whether retrieved chunks are authorized for the caller's role.
- Sensitivity to `silo.rag.similarity-threshold` (default 0.50) and `top-k` (default 8).

## Evaluation Approach

`RetrievalEvaluationIntegrationTest` and `LiveRetrievalEvaluationIntegrationTest` run queries against the vector store and assess the returned chunks. `LiveThresholdOptimizationIntegrationTest` explores threshold sensitivity.

## Deterministic Embeddings

`PgVectorRoleIsolationIntegrationTest` uses a `DeterministicEmbeddingConfig` test bean (a mock `EmbeddingModel`) to make retrieval deterministic for role-isolation assertions.

## Related Documents

- [rag-evaluation.md](./rag-evaluation.md)
- [answer-quality-evaluation.md](./answer-quality-evaluation.md)
- [rag-architecture.md](../02-architecture/rag-architecture.md)
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/RetrievalEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/LiveRetrievalEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/LiveThresholdOptimizationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/RetrievalEvaluationMetrics.java`
- `silo-backend/src/test/resources/eval/retrieval-eval-dataset.json`
- `silo-backend/src/test/resources/eval/threshold-robustness-cases.json`

---
*End of document. Classification: BACKEND — retrieval evaluation.*