---
title: "Answer Quality Evaluation"
document_id: "NERO-09-008"
access_role: "BACKEND"
tenant_id: "nero"
---

# Answer Quality Evaluation

## Purpose and Audience

This document describes how Silo evaluates answer quality: whether generated answers are grounded in retrieved evidence and properly cited.

**Audience:** Backend engineers and product stakeholders.

**Access role:** BACKEND. Answer quality evaluation.

## What Is Measured

- Whether answers are grounded in retrieved authorized chunks.
- Whether citations correspond to real retrieved chunks.
- Whether the model abstains when evidence is insufficient.

## Evaluation Approach

`AnswerEvaluationIntegrationTest` and `LiveAnswerEvaluationIntegrationTest` assess answers against evaluation datasets. `AnswerEvaluationMetrics` computes metrics; `AnswerEvaluationMetricsTest` unit-tests the metric computation.

## Abstention Behavior

When retrieval returns no chunks or evidence is insufficient, the answer is "I don't have enough information in the available documentation to answer that reliably." with empty citations. Evaluation checks that the model abstains appropriately rather than hallucinating.

## Related Documents

- [rag-evaluation.md](./rag-evaluation.md)
- [retrieval-evaluation.md](./retrieval-evaluation.md)
- [citation-and-source-integrity.md](../02-architecture/citation-and-source-integrity.md)
- [retrieval-and-generation-flow.md](../02-architecture/retrieval-and-generation-flow.md)

## Source Paths

- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/AnswerEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/LiveAnswerEvaluationIntegrationTest.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/AnswerEvaluationMetrics.java`
- `silo-backend/src/test/java/com/abhijeetydv/silobackend/service/AnswerEvaluationMetricsTest.java`
- `silo-backend/src/test/resources/eval/answer-eval-dataset.json`
- `silo-backend/src/test/resources/eval/nexora-eval-dataset.json`

---
*End of document. Classification: BACKEND — answer quality evaluation.*