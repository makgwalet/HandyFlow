package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ReleaseRules;

import static org.junit.jupiter.api.Assertions.*;

class ReleaseRulesTest {

    @Test
    void onlyDocumentsAtTheRightStageCanBeReleased() {
        assertNull(ReleaseRules.sourceProblem("ENGAGEMENT_LETTER", "ISSUED"));
        assertNull(ReleaseRules.sourceProblem("ENGAGEMENT_LETTER", "SIGNED"));
        assertNotNull(ReleaseRules.sourceProblem("ENGAGEMENT_LETTER", "DRAFT"));
        assertNotNull(ReleaseRules.sourceProblem("ENGAGEMENT_LETTER", "SUPERSEDED"));
        assertNull(ReleaseRules.sourceProblem("REPRESENTATION_LETTER", "REQUESTED"));
        assertNotNull(ReleaseRules.sourceProblem("REPRESENTATION_LETTER", "DRAFT"));
        assertNotNull(ReleaseRules.sourceProblem("REPRESENTATION_LETTER", "RECEIVED"));
        assertNull(ReleaseRules.sourceProblem("AUDIT_REPORT", "ISSUED"));
        assertNotNull(ReleaseRules.sourceProblem("AUDIT_REPORT", "APPROVED"));
        assertNotNull(ReleaseRules.sourceProblem("AUDIT_REPORT", "DRAFT"));
    }

    @Test
    void workpapersAndAnythingElseAreNotReleasableKinds() {
        assertNotNull(ReleaseRules.sourceProblem("WORKPAPER", "LOCKED"));
        assertNotNull(ReleaseRules.sourceProblem(null, "ISSUED"));
        assertEquals(3, ReleaseRules.KINDS.size());
    }

    @Test
    void theLinkMustBeActiveAndAllowDocuments() {
        assertNull(ReleaseRules.linkProblem("ACTIVE", true));
        assertNotNull(ReleaseRules.linkProblem("ACTIVE", false));
        assertNotNull(ReleaseRules.linkProblem("EXPIRED", true));
        assertNotNull(ReleaseRules.linkProblem("ENDED", true));
        assertNotNull(ReleaseRules.linkProblem(null, true));
    }

    @Test
    void titlesNameTheKindVersionAndEngagement() {
        assertEquals("Audit report (version 2) - FY2026 audit", ReleaseRules.title("AUDIT_REPORT", 2, "FY2026 audit"));
    }

    @Test
    void receiptCanBeAcknowledgedOnce() {
        assertNull(ReleaseRules.ackProblem(false, "thanks"));
        assertNull(ReleaseRules.ackProblem(false, null));
        assertNotNull(ReleaseRules.ackProblem(true, null));
        assertNotNull(ReleaseRules.ackProblem(false, "x".repeat(2001)));
    }
}
