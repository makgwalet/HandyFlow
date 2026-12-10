package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.CommunicationRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class CommunicationRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Test
    void creatingNeedsAKindATitleAndAnAddressee() {
        assertNull(CommunicationRules.createProblem("MANAGEMENT_LETTER", "FY26 letter", "The finance director"));
        assertNull(CommunicationRules.createProblem("GOVERNANCE_COMMUNICATION", "Planning", "Audit committee"));
        assertNotNull(CommunicationRules.createProblem("OTHER", "t", "a"));
        assertNotNull(CommunicationRules.createProblem("MANAGEMENT_LETTER", " ", "a"));
        assertNotNull(CommunicationRules.createProblem("MANAGEMENT_LETTER", "t", null));
        assertNotNull(CommunicationRules.createProblem("MANAGEMENT_LETTER", "x".repeat(201), "a"));
    }

    @Test
    void onlyADraftCanBeChanged() {
        assertNull(CommunicationRules.draftProblem("DRAFT"));
        assertNotNull(CommunicationRules.draftProblem("ISSUED"));
        assertNotNull(CommunicationRules.summaryProblem("x".repeat(10001)));
        assertNull(CommunicationRules.summaryProblem(null));
    }

    @Test
    void aPointNeedsAKindASeverityAndText() {
        assertNull(CommunicationRules.pointProblem("CONTROL_DEFICIENCY", "HIGH", "No segregation of duties", null));
        assertNull(CommunicationRules.pointProblem("OTHER", "LOW", "x", "Do y"));
        assertNotNull(CommunicationRules.pointProblem("X", "HIGH", "x", null));
        assertNotNull(CommunicationRules.pointProblem("OTHER", "URGENT", "x", null));
        assertNotNull(CommunicationRules.pointProblem("OTHER", "LOW", " ", null));
        assertNotNull(CommunicationRules.pointProblem("OTHER", "LOW", "x", "y".repeat(5001)));
    }

    @Test
    void issuingNeedsAPartnerOrManagerContentAndADate() {
        assertNull(CommunicationRules.issueProblem("DRAFT", "PARTNER", 2, null, TODAY, TODAY));
        assertNull(CommunicationRules.issueProblem("DRAFT", "MANAGER", 0, "Nothing to report", TODAY, TODAY));
        assertNotNull(CommunicationRules.issueProblem("ISSUED", "PARTNER", 2, null, TODAY, TODAY));
        assertNotNull(CommunicationRules.issueProblem("DRAFT", "SENIOR", 2, null, TODAY, TODAY));
        assertNotNull(CommunicationRules.issueProblem("DRAFT", null, 2, null, TODAY, TODAY));
        assertNotNull(CommunicationRules.issueProblem("DRAFT", "PARTNER", 0, " ", TODAY, TODAY));
        assertNotNull(CommunicationRules.issueProblem("DRAFT", "PARTNER", 1, null, null, TODAY));
        assertNotNull(CommunicationRules.issueProblem("DRAFT", "PARTNER", 1, null, TODAY.plusDays(1), TODAY));
    }

    @Test
    void responsesFollowIssueAndEachStepHasItsOwnRules() {
        assertNull(CommunicationRules.eventProblem("RESPONSE", "ISSUED", "OPEN", "Management agrees", TODAY, TODAY));
        assertNull(CommunicationRules.eventProblem("RESPONSE", "ISSUED", "RESPONDED", "Further reply", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("RESPONSE", "DRAFT", "OPEN", "x", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("RESPONSE", "ISSUED", "RESOLVED", "x", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("RESPONSE", "ISSUED", "OPEN", " ", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("RESPONSE", "ISSUED", "OPEN", "x", null, TODAY));
        assertNotNull(CommunicationRules.eventProblem("RESPONSE", "ISSUED", "OPEN", "x", TODAY.plusDays(1), TODAY));
        assertNull(CommunicationRules.eventProblem("RESOLVED", "ISSUED", "RESPONDED", "Fixed in the new system", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("RESOLVED", "ISSUED", "RESOLVED", "x", TODAY, TODAY));
        assertNull(CommunicationRules.eventProblem("REOPENED", "ISSUED", "RESOLVED", "Recurred", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("REOPENED", "ISSUED", "OPEN", "x", TODAY, TODAY));
        assertNotNull(CommunicationRules.eventProblem("OTHER", "ISSUED", "OPEN", "x", TODAY, TODAY));
        assertEquals("RESPONDED", CommunicationRules.nextStatus("RESPONSE"));
        assertEquals("RESOLVED", CommunicationRules.nextStatus("RESOLVED"));
        assertEquals("OPEN", CommunicationRules.nextStatus("REOPENED"));
    }
}
