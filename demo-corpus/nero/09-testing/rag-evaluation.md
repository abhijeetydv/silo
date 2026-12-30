---
title: "RAG Evaluation"
document_id: "NERO-09-006"
access_role: "BACKEND"
tenant_id: "nero"
---

# RAG Evaluation

## Purpose and Audience

This document describes Silo's RAG evaluation approach: retrieval and answer quality evaluation using datasets.

**Audience:** Backend engineers and product stakeholders.

**Access role:** BACKEND. RAG evaluation.

## Evaluation Datasets

| Dataset | Purpose |
|---|---|
| `retrieval-eval-dataset.json` | Retrieval quality cases |
| `answer-eval-dataset.json` | Answer quality cases |
| `nexora-eval-dataset.json` | Nexora corpus cases |
| `threshold-robustness-cases.json` | Threshold robustness cases |

## Evaluation Classes

| Class | Purpose |
|---|---|
| `RetrievalEvaluationIntegrationTest` | Retrieval evaluation |
| `LiveRetrievalEvaluationIntegrationTest` | Live retrieval evaluation |
| `LiveThresholdOptimizationIntegrationTest` | Similarity threshold optimization |
| `AnswerEvaluationIntegrationTest` | Answer evaluation |
| `LiveAnswerEvaluationIntegrationTest` | Live answer evaluation |
| `RetrievalEvaluationMetrics` | Retrieval metrics computation |
| `AnswerEvaluationMetrics` | Answer metrics computation |
| `AnswerEvaluationMetricsTest` | Metrics unit tests |

## What Is Evaluated

- Whether relevant chunks are retrieved for a query (retrieval).
- Whether answers are grounded in retrieved evidence (answer quality).
- Sensitivity of results to the similarity threshold (threshold optimization).

## Metrics Reporting

No passing counts, benchmark results, or coverage percentages are reported in this document. Metrics are computed by running the evaluation tests.

## Related Documents

- [retrieval-evaluation.md](./retrieval-evaluation.md)
- [answer-quality-evaluation.md](./answer-quality-evaluation.md)
- [rag-architecture.md](../02-architecture/rag-architecture.md)
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/RetrievalEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/LiveRetrievalEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/LiveThresholdOptimizationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/AnswerEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/LiveAnswerEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/RetrievalEvaluationMetrics.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/AnswerEvaluationMetrics.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/AnswerEvaluationMetricsTest.java`
- `silo-backend/src/test/resources/eval/`

---
*End of document. Classification: BACKEND — RAG evaluation.*