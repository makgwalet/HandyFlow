package za.co.handyflow.platform.auditor.application.internal;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class FirmRequestBridgeRulesTest {

    @Test
    void anItemGoesOnlyOverAnActiveLinkThatAllowsRequestsAndOnlyOnce() {
        assertNull(FirmRequestBridgeRules.sendProblem("REQUESTED", "ACTIVE", true, false));
        assertNotNull(FirmRequestBridgeRules.sendProblem("REQUESTED", "EXPIRED", true, false));
        assertNotNull(FirmRequestBridgeRules.sendProblem("REQUESTED", "ENDED", true, false));
        assertNotNull(FirmRequestBridgeRules.sendProblem("REQUESTED", null, true, false));
        assertNotNull(FirmRequestBridgeRules.sendProblem("REQUESTED", "ACTIVE", false, false));
        assertNotNull(FirmRequestBridgeRules.sendProblem("REQUESTED", "ACTIVE", true, true));
        assertNotNull(FirmRequestBridgeRules.sendProblem("RECEIVED", "ACTIVE", true, false));
        assertNotNull(FirmRequestBridgeRules.sendProblem("ACCEPTED", "ACTIVE", true, false));
    }

    @Test
    void readingTheAnswersNeedsTheSameLink() {
        assertNull(FirmRequestBridgeRules.linkProblem("ACTIVE", true));
        assertNotNull(FirmRequestBridgeRules.linkProblem("ENDED", true));
        assertNotNull(FirmRequestBridgeRules.linkProblem("ACTIVE", false));
    }

    @Test
    void aLongItemTitleIsCutAndItsFullTextKept() {
        String longTitle = "x".repeat(250);
        assertTrue(FirmRequestBridgeRules.requestTitle(longTitle).length() <= FirmRequestBridgeRules.TITLE_MAX);
        assertEquals(longTitle, FirmRequestBridgeRules.requestDescription(longTitle, null));
        assertTrue(FirmRequestBridgeRules.requestDescription(longTitle, "Details").startsWith(longTitle + "\n\nDetails"));
        assertEquals("Bank statements", FirmRequestBridgeRules.requestTitle("  Bank statements "));
        assertEquals("Details", FirmRequestBridgeRules.requestDescription("Bank statements", " Details "));
        assertNull(FirmRequestBridgeRules.requestDescription("Bank statements", "  "));
    }

    @Test
    void sendingBackNeedsAReason() {
        assertNotNull(FirmRequestBridgeRules.noteProblem(" ", true));
        assertNotNull(FirmRequestBridgeRules.noteProblem(null, true));
        assertNull(FirmRequestBridgeRules.noteProblem(null, false));
        assertNull(FirmRequestBridgeRules.noteProblem("Not the right month", true));
        assertNotNull(FirmRequestBridgeRules.noteProblem("x".repeat(4001), false));
    }
}
