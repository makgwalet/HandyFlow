package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.MethodologyRules;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class MethodologyRulesTest {

    @Test void kinds() {
        assertNull(MethodologyRules.kindProblem("PROGRAMME"));
        assertNull(MethodologyRules.kindProblem("WORKPAPER"));
        assertNotNull(MethodologyRules.kindProblem("CHECKLIST"));
        assertNotNull(MethodologyRules.kindProblem(null));
    }

    @Test void proceduresNeedATitleAndKnownWords() {
        assertNull(MethodologyRules.procedureProblem("Agree opening balances", null, null));
        assertNull(MethodologyRules.procedureProblem("Confirm debtors", "EXISTENCE", "CONFIRMATION"));
        assertNotNull(MethodologyRules.procedureProblem(" ", null, null));
        assertNotNull(MethodologyRules.procedureProblem("x".repeat(201), null, null));
        assertNotNull(MethodologyRules.procedureProblem("Test", "TRUTH", null));
        assertNotNull(MethodologyRules.procedureProblem("Test", null, "GUESSWORK"));
    }

    @Test void onlyDraftsAreEditable() {
        assertNull(MethodologyRules.editProblem("DRAFT"));
        assertNotNull(MethodologyRules.editProblem("PUBLISHED"));
        assertNotNull(MethodologyRules.editProblem("RETIRED"));
    }

    @Test void publishingNeedsContent() {
        assertNotNull(MethodologyRules.publishContentProblem("PROGRAMME", 0, null));
        assertNull(MethodologyRules.publishContentProblem("PROGRAMME", 3, null));
        assertNotNull(MethodologyRules.publishContentProblem("WORKPAPER", 0, " "));
        assertNull(MethodologyRules.publishContentProblem("WORKPAPER", 0, "Lead schedule layout"));
    }

    @Test void authorCannotPublishTheirOwnMethod() {
        assertNotNull(MethodologyRules.publishApproverProblem("u1", "u1", List.of("QUALITY_MANAGEMENT_PARTNER")));
        assertNotNull(MethodologyRules.publishApproverProblem("u1", "u2", List.of("AUDIT_ASSOCIATE")));
        assertNull(MethodologyRules.publishApproverProblem("u1", "u2", List.of("QUALITY_MANAGEMENT_PARTNER")));
    }

    @Test void bodyLimits() {
        assertNotNull(MethodologyRules.bodyProblem(""));
        assertNotNull(MethodologyRules.bodyProblem("x".repeat(50_001)));
        assertNull(MethodologyRules.bodyProblem("Layout"));
    }
}
