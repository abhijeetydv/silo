package com.abhijeetydv.silobackend.service;

import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure Java metric calculator for retrieval-only RAG evaluation.
 */
final class RetrievalEvaluationMetrics {

    private RetrievalEvaluationMetrics() {}

    record ChunkKey(String fileName, String sectionTitle, Integer chunkIndex) {
        static ChunkKey fromDocument(Document doc) {
            Map<String, Object> meta = doc.getMetadata();
            String fileName = String.valueOf(meta.getOrDefault("fileName", ""));
            String sectionTitle = String.valueOf(meta.getOrDefault("sectionTitle", ""));
            Integer chunkIndex = meta.get("chunkIndex") instanceof Number n ? n.intValue() : null;
            return new ChunkKey(fileName, sectionTitle, chunkIndex);
        }

        @Override
        public String toString() {
            return fileName + "#" + sectionTitle + "[" + chunkIndex + "]";
        }
    }

    record CaseResult(
            String id,
            String category,
            String role,
            boolean expectEmpty,
            List<ChunkKey> expected,
            List<ChunkKey> retrieved,
            List<ChunkKey> matchedRelevant,
            double recallAt5,
            double precisionAt5,
            double mrr,
            boolean abstained,
            boolean multiDocComplete,
            int unauthorizedCount,
            boolean passed
    ) {}

    record CategorySummary(
            String category,
            int totalCases,
            int passedCases,
            double avgRecallAt5,
            double avgPrecisionAt5,
            double avgMrr
    ) {}

    record EvaluationSummary(
            List<CaseResult> cases,
            Map<String, CategorySummary> byCategory,
            int positiveCases,
            double overallRecallAt5,
            double overallPrecisionAt5,
            double overallMrr,
            int abstentionCases,
            double abstentionAccuracy,
            int multiDocCases,
            int multiDocPassed,
            int totalUnauthorizedCount
    ) {}

    static CaseResult evaluateCase(
            String id,
            String category,
            String callerRole,
            boolean expectEmpty,
            List<ChunkKey> expected,
            List<Document> retrievedDocs) {

        List<ChunkKey> retrievedKeys = new ArrayList<>();
        int unauthorizedCount = 0;

        for (Document doc : retrievedDocs) {
            retrievedKeys.add(ChunkKey.fromDocument(doc));
            String roleStr = String.valueOf(doc.getMetadata().getOrDefault("role", "ADMIN"));
            if (!canAccess(callerRole, roleStr)) {
                unauthorizedCount++;
            }
        }

        // Track remaining unmatched expected chunks so one retrieved chunk cannot satisfy multiple expected chunks.
        List<ChunkKey> remainingExpected = new ArrayList<>(expected);
        List<ChunkKey> matchedRelevant = new ArrayList<>();
        int firstRelevantRank = -1;

        for (int i = 0; i < retrievedKeys.size(); i++) {
            ChunkKey key = retrievedKeys.get(i);
            int matchIdx = remainingExpected.indexOf(key);
            if (matchIdx >= 0) {
                remainingExpected.remove(matchIdx);
                matchedRelevant.add(key);
                if (firstRelevantRank < 0) {
                    firstRelevantRank = i + 1;
                }
            }
        }

        double recallAt5 = expected.isEmpty() ? 0.0 : (double) matchedRelevant.size() / expected.size();
        double precisionAt5 = retrievedKeys.isEmpty() ? 0.0 : (double) matchedRelevant.size() / retrievedKeys.size();
        double mrr = firstRelevantRank > 0 ? 1.0 / firstRelevantRank : 0.0;

        boolean abstained = expectEmpty && retrievedKeys.isEmpty();
        boolean multiDocComplete = "multi-doc".equals(category) && matchedRelevant.size() == expected.size();
        boolean passed = unauthorizedCount == 0 && (expectEmpty ? abstained : matchedRelevant.size() == expected.size());

        return new CaseResult(
                id,
                category,
                callerRole,
                expectEmpty,
                List.copyOf(expected),
                List.copyOf(retrievedKeys),
                List.copyOf(matchedRelevant),
                recallAt5,
                precisionAt5,
                mrr,
                abstained,
                multiDocComplete,
                unauthorizedCount,
                passed);
    }

    static EvaluationSummary summarize(List<CaseResult> results) {
        Map<String, List<CaseResult>> grouped = new LinkedHashMap<>();
        for (CaseResult r : results) {
            grouped.computeIfAbsent(r.category(), k -> new ArrayList<>()).add(r);
        }

        Map<String, CategorySummary> byCategory = new LinkedHashMap<>();
        for (var entry : grouped.entrySet()) {
            List<CaseResult> catResults = entry.getValue();
            List<CaseResult> positive = catResults.stream().filter(c -> !c.expectEmpty()).toList();
            int passed = (int) catResults.stream().filter(CaseResult::passed).count();
            double avgRecall = positive.stream().mapToDouble(CaseResult::recallAt5).average().orElse(0.0);
            double avgPrecision = positive.stream().mapToDouble(CaseResult::precisionAt5).average().orElse(0.0);
            double avgMrr = positive.stream().mapToDouble(CaseResult::mrr).average().orElse(0.0);
            byCategory.put(entry.getKey(),
                    new CategorySummary(entry.getKey(), catResults.size(), passed, avgRecall, avgPrecision, avgMrr));
        }

        List<CaseResult> positiveAll = results.stream().filter(c -> !c.expectEmpty()).toList();
        double overallRecall = positiveAll.stream().mapToDouble(CaseResult::recallAt5).average().orElse(0.0);
        double overallPrecision = positiveAll.stream().mapToDouble(CaseResult::precisionAt5).average().orElse(0.0);
        double overallMrr = positiveAll.stream().mapToDouble(CaseResult::mrr).average().orElse(0.0);

        List<CaseResult> abstentionAll = results.stream().filter(CaseResult::expectEmpty).toList();
        double abstentionAcc = abstentionAll.isEmpty()
                ? 1.0
                : (double) abstentionAll.stream().filter(CaseResult::abstained).count() / abstentionAll.size();

        List<CaseResult> multiDocAll = results.stream().filter(c -> "multi-doc".equals(c.category())).toList();
        int multiDocPassed = (int) multiDocAll.stream().filter(CaseResult::multiDocComplete).count();

        int unauthorizedTotal = results.stream().mapToInt(CaseResult::unauthorizedCount).sum();

        return new EvaluationSummary(
                List.copyOf(results),
                byCategory,
                positiveAll.size(),
                overallRecall,
                overallPrecision,
                overallMrr,
                abstentionAll.size(),
                abstentionAcc,
                multiDocAll.size(),
                multiDocPassed,
                unauthorizedTotal);
    }

    static String formatReport(EvaluationSummary summary) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== SILO RETRIEVAL EVALUATION REPORT ===\n");
        sb.append(String.format("%-8s | %-16s | %-7s | %-7s | %-9s | %-5s | %-6s | %s%n",
                "ID", "Category", "Role", "R@5", "P@5", "MRR", "Status", "Expected -> Retrieved Relevant"));
        sb.append("-".repeat(110)).append('\n');

        for (CaseResult c : summary.cases()) {
            sb.append(String.format("%-8s | %-16s | %-7s | %7.2f | %9.2f | %5.2f | %-6s | %s -> %s%n",
                    c.id(),
                    c.category(),
                    c.role(),
                    c.expectEmpty() ? (c.abstained() ? 1.0 : 0.0) : c.recallAt5(),
                    c.expectEmpty() ? (c.abstained() ? 1.0 : 0.0) : c.precisionAt5(),
                    c.expectEmpty() ? (c.abstained() ? 1.0 : 0.0) : c.mrr(),
                    c.passed() ? "PASS" : "FAIL",
                    c.expected(),
                    c.matchedRelevant()));
        }

        sb.append("\n--- Category Summary ---\n");
        for (CategorySummary cat : summary.byCategory().values()) {
            sb.append(String.format("%-16s | %d/%d passed | avg R@5=%.2f | avg P@5=%.2f | avg MRR=%.2f%n",
                    cat.category(), cat.passedCases(), cat.totalCases(),
                    cat.avgRecallAt5(), cat.avgPrecisionAt5(), cat.avgMrr()));
        }

        sb.append("\n--- Overall Baseline ---\n");
        sb.append(String.format("Positive cases (%d): Recall@5=%.3f, Precision@5=%.3f, MRR=%.3f%n",
                summary.positiveCases(), summary.overallRecallAt5(), summary.overallPrecisionAt5(), summary.overallMrr()));
        sb.append(String.format("Missing-info / Role-restricted abstention (%d): %.1f%%%n",
                summary.abstentionCases(), summary.abstentionAccuracy() * 100.0));
        sb.append(String.format("Multi-document coverage: %d/%d%n",
                summary.multiDocPassed(), summary.multiDocCases()));
        sb.append(String.format("Unauthorized retrieval count: %d%n", summary.totalUnauthorizedCount()));
        sb.append("========================================\n");
        return sb.toString();
    }

    private static boolean canAccess(String callerRole, String requiredRole) {
        int callerLevel = roleLevel(callerRole);
        int requiredLevel = roleLevel(requiredRole);
        return callerLevel >= requiredLevel && requiredLevel > 0;
    }

    private static int roleLevel(String role) {
        if (role == null) return 0;
        return switch (role.trim().toUpperCase(java.util.Locale.ROOT)) {
            case "INTERN" -> 1;
            case "BACKEND" -> 2;
            case "ADMIN" -> 3;
            default -> 0;
        };
    }
}
