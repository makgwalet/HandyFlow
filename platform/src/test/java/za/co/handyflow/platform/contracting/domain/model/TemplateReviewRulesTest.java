package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TemplateReviewRulesTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test
    void someoneElseMayAlwaysRecordIt() {
        assertTrue(TemplateReviewRules.mayRecord(A, B, 5));
        assertTrue(TemplateReviewRules.mayRecord(null, A, 5));
        assertTrue(TemplateReviewRules.mayRecord(A, null, 5));
    }

    @Test
    void theAuthorMayOnlyWhenNobodyElseCan() {
        assertFalse(TemplateReviewRules.mayRecord(A, A, 1));
        assertTrue(TemplateReviewRules.mayRecord(A, A, 0));
        assertTrue(TemplateReviewRules.refusal(1).contains("1 other person can"));
        assertTrue(TemplateReviewRules.refusal(2).contains("2 other people can"));
    }
}
