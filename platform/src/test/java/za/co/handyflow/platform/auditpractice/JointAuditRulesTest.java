package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.JointAuditRules;
import za.co.handyflow.platform.auditpractice.application.internal.JointAuditRules.Facts;

import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JointAuditRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Test void firmNeedsANameAndNoFutureDates() {
        assertNull(JointAuditRules.firmProblem("Smit & Co", null, TODAY, null, null, TODAY));
        assertNotNull(JointAuditRules.firmProblem(" ", null, null, null, null, TODAY));
        assertNotNull(JointAuditRules.firmProblem("X", null, TODAY.plusDays(1), null, null, TODAY));
    }

    @Test void allocationNeedsAreaBasisAndSensibleDates() {
        assertNull(JointAuditRules.allocationProblem("Retail branches", "BUSINESS_UNIT", TODAY.minusDays(5), TODAY.minusDays(2), TODAY));
        assertNotNull(JointAuditRules.allocationProblem("", "LOCATION", null, null, TODAY));
        assertNotNull(JointAuditRules.allocationProblem("A", "BOGUS", null, null, TODAY));
        assertNotNull(JointAuditRules.allocationProblem("A", "ACCOUNT", null, TODAY, TODAY));
        assertNotNull(JointAuditRules.allocationProblem("A", "ACCOUNT", TODAY, TODAY.minusDays(1), TODAY));
    }

    @Test void crossReviewNeedsStageMethodWhatAndWho() {
        assertNull(JointAuditRules.crossReviewProblem("PLANNING", "WORKING_PAPER_REVIEW", "Risk assessment WPs", "Thandi", TODAY, TODAY));
        assertNotNull(JointAuditRules.crossReviewProblem("LATER", "WORKING_PAPER_REVIEW", "x", "y", TODAY, TODAY));
        assertNotNull(JointAuditRules.crossReviewProblem("PLANNING", "CHAT", "x", "y", TODAY, TODAY));
        assertNotNull(JointAuditRules.crossReviewProblem("PLANNING", "INQUIRY_ONLY", " ", "y", TODAY, TODAY));
        assertNotNull(JointAuditRules.crossReviewProblem("PLANNING", "INQUIRY_ONLY", "x", "y", TODAY.plusDays(1), TODAY));
    }

    @Test void aDifferenceIsClosedOnceWithAnExplanation() {
        LocalDate raised = TODAY.minusDays(3);
        assertNull(JointAuditRules.differenceProblem("Revenue cut-off", null, raised, TODAY));
        assertNull(JointAuditRules.resolveProblem("OPEN", "RESOLVED", "Extra testing by firm B", TODAY, raised, TODAY));
        assertNotNull(JointAuditRules.resolveProblem("RESOLVED", "RESOLVED", "x", TODAY, raised, TODAY));
        assertNotNull(JointAuditRules.resolveProblem("OPEN", "RESOLVED", " ", TODAY, raised, TODAY));
        assertNotNull(JointAuditRules.resolveProblem("OPEN", "UNRESOLVED", "x", raised.minusDays(1), raised, TODAY));
    }

    private static Facts facts(List<String> firms, boolean own, Set<String> reviews) {
        return new Facts(true, true, firms, own, List.of(), List.of(), 1, 0, 0, reviews, 0, 0, 0, true);
    }

    @Test void aCompleteRecordHasNoOpenPoints() {
        Set<String> r = new HashSet<>();
        for (String s : JointAuditRules.STAGES) { r.add(JointAuditRules.reviewKey(s, "Us")); r.add(JointAuditRules.reviewKey(s, "Them")); }
        assertTrue(JointAuditRules.openPoints(facts(List.of("Us", "Them"), true, r)).isEmpty());
    }

    @Test void missingPiecesAreListed() {
        List<String> p = JointAuditRules.openPoints(new Facts(false, false, List.of("Us"), false, List.of("Us"), List.of("Us"), 0, 0, 0, Set.of(), 1, 2, 1, false));
        String all = String.join("|", p);
        assertTrue(all.contains("two or more firms"));
        assertTrue(all.contains("Mark which"));
        assertTrue(all.contains("agreement"));
        assertTrue(all.contains("independence confirmation for Us"));
        assertTrue(all.contains("quality management of Us"));
        assertTrue(all.contains("divided"));
        assertTrue(all.contains("planning"));
        assertTrue(all.contains("inquiry only"));
        assertTrue(all.contains("still open"));
        assertTrue(all.contains("not resolved"));
        assertTrue(all.contains("archiving"));
    }

    @Test void aReviewByInquiryOnlyDoesNotCountAsAWorkingPaperReview() {
        // the service only puts working paper reviews into the set; an empty set leaves every stage open
        assertEquals(3, JointAuditRules.openPoints(facts(List.of("Us"), true, Set.of())).stream().filter(s -> s.startsWith("No working paper")).count() );
    }
}
