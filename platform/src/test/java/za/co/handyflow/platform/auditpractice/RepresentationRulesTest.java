package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.RepresentationRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class RepresentationRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Test
    void textIsRequiredAndOnlyDraftsChange() {
        assertNull(RepresentationRules.bodyProblem("Text"));
        assertNotNull(RepresentationRules.bodyProblem(" "));
        assertNull(RepresentationRules.editProblem("DRAFT"));
        assertNotNull(RepresentationRules.editProblem("REQUESTED"));
        assertNotNull(RepresentationRules.editProblem("RECEIVED"));
    }

    @Test
    void requestingNeedsADraftAndADate() {
        assertNull(RepresentationRules.requestProblem("DRAFT", TODAY, TODAY));
        assertNotNull(RepresentationRules.requestProblem("REQUESTED", TODAY, TODAY));
        assertNotNull(RepresentationRules.requestProblem("DRAFT", null, TODAY));
        assertNotNull(RepresentationRules.requestProblem("DRAFT", TODAY.plusDays(1), TODAY));
    }

    @Test
    void receivingNeedsASignerAndASensibleDate() {
        LocalDate sent = TODAY.minusDays(5);
        assertNull(RepresentationRules.receivedProblem("REQUESTED", sent, TODAY, "A Client", TODAY));
        assertNotNull(RepresentationRules.receivedProblem("DRAFT", sent, TODAY, "A Client", TODAY));
        assertNotNull(RepresentationRules.receivedProblem("REQUESTED", sent, TODAY, " ", TODAY));
        assertNotNull(RepresentationRules.receivedProblem("REQUESTED", sent, null, "A Client", TODAY));
        assertNotNull(RepresentationRules.receivedProblem("REQUESTED", sent, TODAY.plusDays(1), "A Client", TODAY));
        assertNotNull(RepresentationRules.receivedProblem("REQUESTED", sent, sent.minusDays(1), "A Client", TODAY));
    }

    @Test
    void declineNeedsWhatManagementSaid() {
        assertNull(RepresentationRules.declinedProblem("REQUESTED", "Refused to sign"));
        assertNotNull(RepresentationRules.declinedProblem("REQUESTED", ""));
        assertNotNull(RepresentationRules.declinedProblem("RECEIVED", "x"));
    }
}
