package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.TransparencyRules;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TransparencyRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test
    void periodAndTextAreRequired() {
        assertNull(TransparencyRules.bodyProblem("FY2026", "Text"));
        assertNotNull(TransparencyRules.bodyProblem(" ", "Text"));
        assertNotNull(TransparencyRules.bodyProblem("FY2026", " "));
        assertNull(TransparencyRules.editProblem("DRAFT"));
        assertNotNull(TransparencyRules.editProblem("APPROVED"));
        assertNotNull(TransparencyRules.editProblem("PUBLISHED"));
    }

    @Test
    void approvalNeedsAFirmLeaderOtherThanTheDrafter() {
        assertNull(TransparencyRules.approveProblem("DRAFT", A, B, List.of("MANAGING_PARTNER")));
        assertNull(TransparencyRules.approveProblem("DRAFT", A, B, List.of("SENIOR_AUDITOR", "QUALITY_MANAGEMENT_PARTNER")));
        assertNotNull(TransparencyRules.approveProblem("DRAFT", A, A, List.of("MANAGING_PARTNER")));
        assertNotNull(TransparencyRules.approveProblem("DRAFT", A, B, List.of("SENIOR_AUDITOR")));
        assertNotNull(TransparencyRules.approveProblem("DRAFT", A, B, List.of()));
        assertNotNull(TransparencyRules.approveProblem("APPROVED", A, B, List.of("FIRM_OWNER")));
    }

    @Test
    void withdrawingAndPublishing() {
        assertNull(TransparencyRules.withdrawProblem("APPROVED", "Figures changed"));
        assertNotNull(TransparencyRules.withdrawProblem("APPROVED", " "));
        assertNotNull(TransparencyRules.withdrawProblem("PUBLISHED", "x"));
        assertNull(TransparencyRules.publishProblem("APPROVED", TODAY, TODAY));
        assertNotNull(TransparencyRules.publishProblem("DRAFT", TODAY, TODAY));
        assertNotNull(TransparencyRules.publishProblem("APPROVED", null, TODAY));
        assertNotNull(TransparencyRules.publishProblem("APPROVED", TODAY.plusDays(1), TODAY));
    }
}
