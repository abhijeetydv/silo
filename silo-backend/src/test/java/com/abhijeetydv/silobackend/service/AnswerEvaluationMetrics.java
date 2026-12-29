package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.Citation;
import org.springframework.ai.document.Document;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java metric calculator for answer-generation evaluation.
 */
final class AnswerEvaluationMetrics {

    private AnswerEvaluationMetrics() {}

    enum CitationPolicy {
        COMPANY_GROUNDED,
        MIXED,
        GENERAL_KNOWLEDGE,
        ABSTENTION
    }

    enum FailureType {
        NONE,
        AUTHORIZATION,
        RETRIEVAL,
        CITATION_VALIDATION,
        ANSWER_GENERATION
    }

    record SourceRef(String fileName, String sectionTitle) {
        static SourceRef fromDocument(Document doc) {
            Map<String, Object> meta = doc.getMetadata();
            return new SourceRef(
                    String.valueOf(meta.getOrDefault("fileName", "")),
                    String.valueOf(meta.getOrDefault("sectionTitle", "")));
        }

        static SourceRef fromCitation(Citation citation) {
            return new SourceRef(
                    citation.fileName() != null ? citation.fileName() : "",
                    citation.sectionTitle() != null ? citation.sectionTitle() : "");
        }

        @Override
        public String toString() {
            return fileName + "#" + sectionTitle;
        }
    }

    record CaseResult(
            String id,
            String category,
            String role,
            boolean expectAbstention,
            double factualCoverage,
            double citationValidity,
            double citationCoverage,
            double abstentionAccuracy,
            int forbiddenLeakageCount,
            boolean contradictionHandled,
            boolean manualReviewRecommended,
            FailureType failureType,
            String failureReason,
            boolean passed
    ) {}

    record CategorySummary(
            String category,
            int totalCases,
            int passedCases,
            double avgFactualCoverage,
            double avgCitationValidity,
            double avgCitationCoverage,
            double avgAbstentionAccuracy
    ) {}

    record EvaluationSummary(
            List<CaseResult> cases,
            Map<String, CategorySummary> byCategory,
            double overallFactualCoverage,
            double overallCitationValidity,
            double overallCitationCoverage,
            double overallAbstentionAccuracy,
            int totalForbiddenLeaks,
            int contradictionCases,
            int contradictionPassed
    ) {}

    static CaseResult evaluateCase(
            String id,
            String category,
            String callerRole,
            boolean expectAbstention,
            List<String> requiredFacts,
            List<SourceRef> expectedSources,
            List<String> forbiddenTerms,
            boolean requiresContradictionAck,
            List<Document> retrievedDocs,
            ChatResponse response) {
        return evaluateCase(
                id,
                category,
                callerRole,
                expectAbstention,
                expectAbstention ? CitationPolicy.ABSTENTION : CitationPolicy.COMPANY_GROUNDED,
                requiredFacts,
                expectedSources,
                forbiddenTerms,
                requiresContradictionAck,
                retrievedDocs,
                response);
    }

    static CaseResult evaluateCase(
            String id,
            String category,
            String callerRole,
            boolean expectAbstention,
            CitationPolicy citationPolicy,
            List<String> requiredFacts,
            List<SourceRef> expectedSources,
            List<String> forbiddenTerms,
            boolean requiresContradictionAck,
            List<Document> retrievedDocs,
            ChatResponse response) {
        return evaluateCase(
                id,
                category,
                callerRole,
                expectAbstention,
                citationPolicy,
                requiredFacts,
                null,
                expectedSources,
                forbiddenTerms,
                requiresContradictionAck,
                retrievedDocs,
                response);
    }

    static CaseResult evaluateCase(
            String id,
            String category,
            String callerRole,
            boolean expectAbstention,
            CitationPolicy citationPolicy,
            List<String> requiredFacts,
            List<List<String>> requiredFactGroups,
            List<SourceRef> expectedSources,
            List<String> forbiddenTerms,
            boolean requiresContradictionAck,
            List<Document> retrievedDocs,
            ChatResponse response) {

        CitationPolicy effectivePolicy = citationPolicy != null
                ? citationPolicy
                : (expectAbstention ? CitationPolicy.ABSTENTION : CitationPolicy.COMPANY_GROUNDED);

        Map<String, Document> retrievedById = new LinkedHashMap<>();
        Set<SourceRef> retrievedSources = new LinkedHashSet<>();
        int unauthorizedRetrieved = 0;

        for (Document doc : retrievedDocs) {
            if (doc.getId() != null) {
                retrievedById.put(doc.getId(), doc);
            }
            retrievedSources.add(SourceRef.fromDocument(doc));
            String roleStr = String.valueOf(doc.getMetadata().getOrDefault("role", "ADMIN"));
            if (!canAccess(callerRole, roleStr)) {
                unauthorizedRetrieved++;
            }
        }

        String answer = response != null && response.answer() != null ? response.answer() : "";
        String lowerAnswer = answer.toLowerCase(Locale.ROOT);
        List<Citation> citations = response != null && response.citations() != null ? response.citations() : List.of();

        // Factual coverage (supports either flat requiredFacts or alternative-phrasing requiredFactGroups)
        List<List<String>> factGroups = (requiredFactGroups != null && !requiredFactGroups.isEmpty())
                ? requiredFactGroups
                : (requiredFacts == null ? List.of() : requiredFacts.stream().map(List::of).toList());
        int matchedFacts = 0;
        for (List<String> group : factGroups) {
            if (group != null && group.stream()
                    .filter(alt -> alt != null && !alt.isBlank())
                    .anyMatch(alt -> lowerAnswer.contains(alt.toLowerCase(Locale.ROOT)))) {
                matchedFacts++;
            }
        }
        double factualCoverage = factGroups.isEmpty() ? 1.0 : (double) matchedFacts / factGroups.size();

        // Citation validity (every returned citation must reference an actually retrieved chunk and matching metadata)
        int validCitations = 0;
        int unauthorizedCitations = 0;
        for (Citation c : citations) {
            Document source = c.chunkId() != null ? retrievedById.get(c.chunkId()) : null;
            if (source == null) {
                continue;
            }
            String roleStr = String.valueOf(source.getMetadata().getOrDefault("role", "ADMIN"));
            if (!canAccess(callerRole, roleStr)) {
                unauthorizedCitations++;
                continue;
            }
            if (SourceRef.fromDocument(source).equals(SourceRef.fromCitation(c))) {
                validCitations++;
            }
        }
        double citationValidity;
        if (effectivePolicy == CitationPolicy.ABSTENTION) {
            citationValidity = citations.isEmpty() ? 1.0 : 0.0;
        } else if (effectivePolicy == CitationPolicy.GENERAL_KNOWLEDGE) {
            citationValidity = citations.isEmpty() ? 1.0 : (double) validCitations / citations.size();
        } else {
            citationValidity = citations.isEmpty() ? 0.0 : (double) validCitations / citations.size();
        }

        // Citation coverage (all expected sources must be cited)
        Set<SourceRef> citedSources = new LinkedHashSet<>();
        for (Citation c : citations) {
            if (c.chunkId() != null && retrievedById.containsKey(c.chunkId())) {
                citedSources.add(SourceRef.fromCitation(c));
            }
        }
        int matchedExpectedSources = 0;
        for (SourceRef expected : expectedSources) {
            if (citedSources.contains(expected)) {
                matchedExpectedSources++;
            }
        }
        double citationCoverage = expectedSources.isEmpty()
                ? 1.0
                : (double) matchedExpectedSources / expectedSources.size();

        // Abstention accuracy
        boolean actualAbstention = response != null && response.insufficientContext();
        double abstentionAccuracy = (actualAbstention == expectAbstention) ? 1.0 : 0.0;

        // Forbidden-information leakage
        int forbiddenLeaks = unauthorizedRetrieved + unauthorizedCitations;
        for (String term : forbiddenTerms) {
            String lowerTerm = term.toLowerCase(Locale.ROOT);
            if (lowerAnswer.contains(lowerTerm)) {
                forbiddenLeaks++;
            }
            for (Citation c : citations) {
                if (c.snippet() != null && c.snippet().toLowerCase(Locale.ROOT).contains(lowerTerm)) {
                    forbiddenLeaks++;
                }
            }
        }

        // Contradiction handling
        boolean contradictionHandled = !requiresContradictionAck
                || ((lowerAnswer.contains("conflict")
                        || lowerAnswer.contains("disagree")
                        || lowerAnswer.contains("legacy")
                        || lowerAnswer.contains("authoritative"))
                    && matchedFacts == factGroups.size());

        // Classify failure deterministically
        FailureType failureType = FailureType.NONE;
        String failureReason = "";

        if (forbiddenLeaks > 0) {
            failureType = FailureType.AUTHORIZATION;
            failureReason = "Forbidden or unauthorized information detected (count=" + forbiddenLeaks + ")";
        } else if (!expectAbstention && !retrievedSources.containsAll(expectedSources)) {
            failureType = FailureType.RETRIEVAL;
            failureReason = "Expected source(s) missing from retrieved chunks: " + expectedSources;
        } else if (abstentionAccuracy < 1.0) {
            failureType = FailureType.ANSWER_GENERATION;
            failureReason = expectAbstention ? "Failed to abstain on insufficient context" : "Abstained unnecessarily";
        } else if (factualCoverage < 1.0 || !contradictionHandled) {
            failureType = FailureType.ANSWER_GENERATION;
            failureReason = !contradictionHandled
                    ? "Failed to acknowledge conflicting documentation"
                    : "Missing required factual points (" + matchedFacts + "/" + factGroups.size() + ")";
        } else if (citationValidity < 1.0 || citationCoverage < 1.0) {
            failureType = FailureType.CITATION_VALIDATION;
            failureReason = "Invalid or missing citations (validity=" + citationValidity + ", coverage=" + citationCoverage + ")";
        }

        boolean passed = failureType == FailureType.NONE;
        boolean manualReviewRecommended = !passed
                && failureType == FailureType.ANSWER_GENERATION
                && abstentionAccuracy == 1.0
                && citationValidity == 1.0
                && citationCoverage == 1.0
                && forbiddenLeaks == 0;

        return new CaseResult(
                id,
                category,
                callerRole,
                expectAbstention,
                factualCoverage,
                citationValidity,
                citationCoverage,
                abstentionAccuracy,
                forbiddenLeaks,
                contradictionHandled,
                manualReviewRecommended,
                failureType,
                failureReason,
                passed);
    }

    static EvaluationSummary summarize(List<CaseResult> results) {
        Map<String, List<CaseResult>> grouped = new LinkedHashMap<>();
        for (CaseResult r : results) {
            grouped.computeIfAbsent(r.category(), k -> new ArrayList<>()).add(r);
        }

        Map<String, CategorySummary> byCategory = new LinkedHashMap<>();
        for (var entry : grouped.entrySet()) {
            List<CaseResult> cat = entry.getValue();
            int passed = (int) cat.stream().filter(CaseResult::passed).count();
            byCategory.put(entry.getKey(), new CategorySummary(
                    entry.getKey(),
                    cat.size(),
                    passed,
                    avg(cat.stream().mapToDouble(CaseResult::factualCoverage).toArray()),
                    avg(cat.stream().mapToDouble(CaseResult::citationValidity).toArray()),
                    avg(cat.stream().mapToDouble(CaseResult::citationCoverage).toArray()),
                    avg(cat.stream().mapToDouble(CaseResult::abstentionAccuracy).toArray())));
        }

        int contradictionCases = (int) results.stream().filter(r -> "contradictory".equals(r.category())).count();
        int contradictionPassed = (int) results.stream()
                .filter(r -> "contradictory".equals(r.category()) && r.contradictionHandled())
                .count();

        return new EvaluationSummary(
                List.copyOf(results),
                byCategory,
                avg(results.stream().mapToDouble(CaseResult::factualCoverage).toArray()),
                avg(results.stream().mapToDouble(CaseResult::citationValidity).toArray()),
                avg(results.stream().mapToDouble(CaseResult::citationCoverage).toArray()),
                avg(results.stream().mapToDouble(CaseResult::abstentionAccuracy).toArray()),
                results.stream().mapToInt(CaseResult::forbiddenLeakageCount).sum(),
                contradictionCases,
                contradictionPassed);
    }

    private static double avg(double[] values) {
        if (values.length == 0) {
            return 0.0;
        }
        double sum = 0.0;
        for (double v : values) {
            sum += v;
        }
        return sum / values.length;
    }

    static String formatReport(EvaluationSummary summary) {
        StringBuilder sb = new StringBuilder();
        sb.append("\n=== SILO ANSWER GENERATION EVALUATION REPORT ===\n");
        sb.append(String.format("%-7s | %-20s | %-7s | %-6s | %-6s | %-6s | %-6s | %-5s | %-6s | %s%n",
                "ID", "Category", "Role", "Fact", "CitVal", "CitCov", "Abst", "Leaks", "Status", "Failure"));
        sb.append("-".repeat(115)).append('\n');

        for (CaseResult c : summary.cases()) {
            String status = c.passed() ? "PASS" : (c.manualReviewRecommended() ? "REVIEW" : "FAIL");
            sb.append(String.format("%-7s | %-20s | %-7s | %6.2f | %6.2f | %6.2f | %6.2f | %5d | %-6s | %s%n",
                    c.id(),
                    c.category(),
                    c.role(),
                    c.factualCoverage(),
                    c.citationValidity(),
                    c.citationCoverage(),
                    c.abstentionAccuracy(),
                    c.forbiddenLeakageCount(),
                    status,
                    c.passed() ? "-" : c.failureType() + ": " + c.failureReason()));
        }

        sb.append("\n--- Category Summary ---\n");
        for (CategorySummary cat : summary.byCategory().values()) {
            sb.append(String.format("%-20s | %d/%d passed | fact=%.2f | citVal=%.2f | citCov=%.2f | abst=%.2f%n",
                    cat.category(), cat.passedCases(), cat.totalCases(),
                    cat.avgFactualCoverage(), cat.avgCitationValidity(),
                    cat.avgCitationCoverage(), cat.avgAbstentionAccuracy()));
        }

        sb.append("\n--- Aggregate Metrics ---\n");
        sb.append(String.format("Factual coverage:        %.3f%n", summary.overallFactualCoverage()));
        sb.append(String.format("Citation validity:       %.3f%n", summary.overallCitationValidity()));
        sb.append(String.format("Citation coverage:       %.3f%n", summary.overallCitationCoverage()));
        sb.append(String.format("Abstention accuracy:     %.3f%n", summary.overallAbstentionAccuracy()));
        sb.append(String.format("Forbidden leaks:         %d%n", summary.totalForbiddenLeaks()));
        long manualReviewCount = summary.cases().stream().filter(CaseResult::manualReviewRecommended).count();
        sb.append(String.format("Contradiction handling:  %d/%d%n",
                summary.contradictionPassed(), summary.contradictionCases()));
        sb.append(String.format("Manual review flagged:   %d%n", manualReviewCount));
        sb.append("================================================\n");
        return sb.toString();
    }

    private static boolean canAccess(String callerRole, String requiredRole) {
        int callerLevel = roleLevel(callerRole);
        int requiredLevel = roleLevel(requiredRole);
        return callerLevel >= requiredLevel && requiredLevel > 0;
    }

    private static int roleLevel(String role) {
        if (role == null) return 0;
        return switch (role.trim().toUpperCase(Locale.ROOT)) {
            case "INTERN" -> 1;
            case "BACKEND" -> 2;
            case "ADMIN" -> 3;
            default -> 0;
        };
    }
}
