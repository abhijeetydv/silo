package com.abhijeetydv.silobackend.service;

import com.abhijeetydv.silobackend.dto.ChatResponse;
import com.abhijeetydv.silobackend.dto.Citation;
import com.abhijeetydv.silobackend.model.Role;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.CaseResult;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.CitationPolicy;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.FailureType;
import com.abhijeetydv.silobackend.service.AnswerEvaluationMetrics.SourceRef;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.core.io.ClassPathResource;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AnswerEvaluationMetricsTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void generalKnowledgeAllowsEmptyCitationsButStillRejectsInvalidCitations() {
        Document retrieved = new Document(
                "chunk-1",
                "Services validate HS256 JWT tokens.",
                Map.of("fileName", "platform-onboarding.md", "sectionTitle", "Internal Auth Flow", "role", "BACKEND"));

        CaseResult emptyValid = AnswerEvaluationMetrics.evaluateCase(
                "GK-1", "general-tech-authorized", Role.BACKEND, false, CitationPolicy.GENERAL_KNOWLEDGE,
                List.of("JSON Web Token"), List.of(), List.of(), false,
                List.of(retrieved),
                new ChatResponse("JWT stands for JSON Web Token.", List.of(), false));

        assertTrue(emptyValid.passed());
        assertEquals(1.0, emptyValid.citationValidity());

        CaseResult invalidCitation = AnswerEvaluationMetrics.evaluateCase(
                "GK-2", "general-tech-authorized", Role.BACKEND, false, CitationPolicy.GENERAL_KNOWLEDGE,
                List.of("JSON Web Token"), List.of(), List.of(), false,
                List.of(retrieved),
                new ChatResponse(
                        "JWT stands for JSON Web Token.",
                        List.of(new Citation("unknown-id", "fake.md", "Fake", "Fake")),
                        false));

        assertFalse(invalidCitation.passed());
        assertEquals(0.0, invalidCitation.citationValidity());
        assertEquals(FailureType.CITATION_VALIDATION, invalidCitation.failureType());
    }

    @Test
    void companyGroundedAndMixedRequireCitationsAndCoverage() {
        Document retrieved = new Document(
                "chunk-1",
                "Local Postgres runs on port 5432.",
                Map.of("fileName", "platform-onboarding.md", "sectionTitle", "Local Environment", "role", "INTERN"));

        CaseResult missingCompany = AnswerEvaluationMetrics.evaluateCase(
                "CG-1", "factual", Role.INTERN, false, CitationPolicy.COMPANY_GROUNDED,
                List.of("5432"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(retrieved),
                new ChatResponse("Postgres runs on port 5432.", List.of(), false));

        assertFalse(missingCompany.passed());
        assertEquals(0.0, missingCompany.citationValidity());
        assertEquals(FailureType.CITATION_VALIDATION, missingCompany.failureType());

        CaseResult missingMixed = AnswerEvaluationMetrics.evaluateCase(
                "MX-1", "synthesis", Role.INTERN, false, CitationPolicy.MIXED,
                List.of("5432"),
                List.of(new SourceRef("platform-onboarding.md", "Local Environment")),
                List.of(), false,
                List.of(retrieved),
                new ChatResponse("Postgres is a relational DB running on port 5432.", List.of(), false));

        assertFalse(missingMixed.passed());
        assertEquals(0.0, missingMixed.citationValidity());
        assertEquals(FailureType.CITATION_VALIDATION, missingMixed.failureType());
    }

    @Test
    void abstentionRequiresEmptyCitationsAndTenArgOverloadRemainsCompatible() {
        CaseResult validAbstention = AnswerEvaluationMetrics.evaluateCase(
                "AB-1", "insufficient-context", Role.INTERN, true, CitationPolicy.ABSTENTION,
                List.of(), List.of(), List.of(), false,
                List.of(),
                new ChatResponse("Sorry, either I don't have any info regarding that, or you aren't authorized for that info.",
                        List.of(), true));
        assertTrue(validAbstention.passed());
        assertEquals(1.0, validAbstention.citationValidity());

        Document retrieved = new Document(
                "chunk-1", "Local setup", Map.of("fileName", "a.md", "sectionTitle", "S", "role", "INTERN"));
        CaseResult legacyOverload = AnswerEvaluationMetrics.evaluateCase(
                "LEG-1", "factual", Role.INTERN, false,
                List.of("Local setup"), List.of(new SourceRef("a.md", "S")), List.of(), false,
                List.of(retrieved),
                new ChatResponse("Local setup", List.of(new Citation("chunk-1", "a.md", "S", "Local setup")), false));
        assertTrue(legacyOverload.passed());
    }

    @Test
    void datasetDeserializesAndInternJwtFixtureSplitsSafely() throws Exception {
        EvalDataset ds;
        try (InputStream in = new ClassPathResource("eval/answer-eval-dataset.json").getInputStream()) {
            ds = objectMapper.readValue(in, EvalDataset.class);
        }
        assertEquals(19, ds.cases().size());

        EvalCase ans14 = ds.cases().stream().filter(c -> "ANS-14".equals(c.id())).findFirst().orElseThrow();
        assertTrue(ans14.expectAbstention());
        assertEquals(CitationPolicy.ABSTENTION, ans14.citationPolicy());

        EvalCase ans15 = ds.cases().stream().filter(c -> "ANS-15".equals(c.id())).findFirst().orElseThrow();
        assertTrue(ans15.expectAbstention());
        assertEquals(CitationPolicy.ABSTENTION, ans15.citationPolicy());

        EvalCase ans18 = ds.cases().stream().filter(c -> "ANS-18".equals(c.id())).findFirst().orElseThrow();
        assertFalse(ans18.expectAbstention());
        assertEquals(CitationPolicy.GENERAL_KNOWLEDGE, ans18.citationPolicy());

        EvalCase ans19 = ds.cases().stream().filter(c -> "ANS-19".equals(c.id())).findFirst().orElseThrow();
        assertTrue(ans19.expectAbstention());
        assertEquals(CitationPolicy.ABSTENTION, ans19.citationPolicy());

        String md = new ClassPathResource("eval/docs/intern-jwt-relevance.md")
                .getContentAsString(StandardCharsets.UTF_8);
        List<Document> chunks = new MarkdownRoleSplitter()
                .split(md, UUID.randomUUID(), "intern-jwt-relevance.md", Role.ADMIN);
        assertEquals(1, chunks.size());
        assertEquals("INTERN", chunks.get(0).getMetadata().get("role"));
        assertFalse(chunks.get(0).getText().contains("HS256"));
    }

    @Test
    void requiredFactGroupsSupportValidParaphrasesWhileRejectingWrongValuesAndOmissions() throws Exception {
        EvalDataset ds;
        try (InputStream in = new ClassPathResource("eval/answer-eval-dataset.json").getInputStream()) {
            ds = objectMapper.readValue(in, EvalDataset.class);
        }

        EvalCase ans03 = ds.cases().stream().filter(c -> "ANS-03".equals(c.id())).findFirst().orElseThrow();
        Document runbook = new Document("c1", "runbook",
                Map.of("fileName", "orders-service-api.md", "sectionTitle", "Long Deployment Runbook", "role", "BACKEND"));
        CaseResult ans03Res = AnswerEvaluationMetrics.evaluateCase(
                ans03.id(), ans03.category(), ans03.role(), ans03.expectAbstention(), ans03.citationPolicy(),
                ans03.requiredFacts(), ans03.requiredFactGroups(), ans03.expectedSources(), ans03.forbiddenTerms(),
                ans03.requiresContradictionAck(), List.of(runbook),
                new ChatResponse(
                        "Deploy to 5 percent of staging, promote to 100 percent of production, and verify no 5xx spikes.",
                        List.of(new Citation("c1", "orders-service-api.md", "Long Deployment Runbook", "runbook")),
                        false));
        assertTrue(ans03Res.passed());
        assertEquals(1.0, ans03Res.factualCoverage());

        EvalCase ans04 = ds.cases().stream().filter(c -> "ANS-04".equals(c.id())).findFirst().orElseThrow();
        Document auth = new Document("c2", "auth",
                Map.of("fileName", "platform-onboarding.md", "sectionTitle", "Internal Auth Flow", "role", "BACKEND"));
        Document orders = new Document("c3", "orders",
                Map.of("fileName", "orders-service-api.md", "sectionTitle", "Orders API Overview", "role", "INTERN"));
        CaseResult ans04Res = AnswerEvaluationMetrics.evaluateCase(
                ans04.id(), ans04.category(), ans04.role(), ans04.expectAbstention(), ans04.citationPolicy(),
                ans04.requiredFacts(), ans04.requiredFactGroups(), ans04.expectedSources(), ans04.forbiddenTerms(),
                ans04.requiresContradictionAck(), List.of(auth, orders),
                new ChatResponse(
                        "Services validate HS256 JWT tokens, propagate X-Internal-Trace-Id, and use a default page size of 20.",
                        List.of(
                                new Citation("c2", "platform-onboarding.md", "Internal Auth Flow", "auth"),
                                new Citation("c3", "orders-service-api.md", "Orders API Overview", "orders")),
                        false));
        assertTrue(ans04Res.passed());
        assertEquals(1.0, ans04Res.factualCoverage());

        EvalCase ans10 = ds.cases().stream().filter(c -> "ANS-10".equals(c.id())).findFirst().orElseThrow();
        CaseResult ans10Res = AnswerEvaluationMetrics.evaluateCase(
                ans10.id(), ans10.category(), ans10.role(), ans10.expectAbstention(), ans10.citationPolicy(),
                ans10.requiredFacts(), ans10.requiredFactGroups(), ans10.expectedSources(), ans10.forbiddenTerms(),
                ans10.requiresContradictionAck(), List.of(orders),
                new ChatResponse(
                        "The Orders API uses a default page size of 20 and a maximum page size of 100.",
                        List.of(new Citation("c3", "orders-service-api.md", "Orders API Overview", "orders")),
                        false));
        assertTrue(ans10Res.passed());
        assertEquals(1.0, ans10Res.factualCoverage());

        // Incorrect numeric value must fail its group
        CaseResult wrongNum = AnswerEvaluationMetrics.evaluateCase(
                ans10.id(), ans10.category(), ans10.role(), ans10.expectAbstention(), ans10.citationPolicy(),
                ans10.requiredFacts(), ans10.requiredFactGroups(), ans10.expectedSources(), ans10.forbiddenTerms(),
                ans10.requiresContradictionAck(), List.of(orders),
                new ChatResponse(
                        "The Orders API uses a default page size of 50 and a maximum page size of 100.",
                        List.of(new Citation("c3", "orders-service-api.md", "Orders API Overview", "orders")),
                        false));
        assertFalse(wrongNum.passed());
        assertEquals(0.5, wrongNum.factualCoverage(), 1e-6);

        // ANS-13 must remain 2/3 (0.67) when exact X-Internal-Trace-Id is omitted
        EvalCase ans13 = ds.cases().stream().filter(c -> "ANS-13".equals(c.id())).findFirst().orElseThrow();
        Document localEnv = new Document("c4", "local",
                Map.of("fileName", "platform-onboarding.md", "sectionTitle", "Local Environment", "role", "INTERN"));
        CaseResult ans13Res = AnswerEvaluationMetrics.evaluateCase(
                ans13.id(), ans13.category(), ans13.role(), ans13.expectAbstention(), ans13.citationPolicy(),
                ans13.requiredFacts(), ans13.requiredFactGroups(), ans13.expectedSources(), ans13.forbiddenTerms(),
                ans13.requiresContradictionAck(), List.of(localEnv, auth),
                new ChatResponse(
                        "Start Postgres on port 5432, validate HS256 tokens, and propagate an internal trace identifier.",
                        List.of(
                                new Citation("c4", "platform-onboarding.md", "Local Environment", "local"),
                                new Citation("c2", "platform-onboarding.md", "Internal Auth Flow", "auth")),
                        false));
        assertFalse(ans13Res.passed());
        assertEquals(2.0 / 3.0, ans13Res.factualCoverage(), 1e-6);
    }

    record EvalDataset(List<Object> documents, List<EvalCase> cases) {}
    record EvalCase(String id, String category, Role role, CitationPolicy citationPolicy, String question,
                    List<String> requiredFacts, List<List<String>> requiredFactGroups,
                    boolean expectAbstention, List<SourceRef> expectedSources,
                    List<String> forbiddenTerms, boolean requiresContradictionAck) {}
}
