package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.SecurityIncidentRules;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class SecurityIncidentRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 10);

    @Test void creationNeedsKindTextAndSaneDates() {
        assertNull(SecurityIncidentRules.createProblem("MALWARE", "Laptop infected", TODAY, TODAY.minusDays(2), "UNKNOWN", TODAY));
        assertNotNull(SecurityIncidentRules.createProblem("X", "d", TODAY, null, "NO", TODAY));
        assertNotNull(SecurityIncidentRules.createProblem("MALWARE", " ", TODAY, null, "NO", TODAY));
        assertNotNull(SecurityIncidentRules.createProblem("MALWARE", "d", TODAY.plusDays(1), null, "NO", TODAY));
        assertNotNull(SecurityIncidentRules.createProblem("MALWARE", "d", TODAY, TODAY.plusDays(1), "NO", TODAY));
        assertNotNull(SecurityIncidentRules.createProblem("MALWARE", "d", TODAY, null, "MAYBE", TODAY));
        assertNotNull(SecurityIncidentRules.createProblem("MALWARE", "x".repeat(5001), TODAY, null, "NO", TODAY));
    }
    @Test void personalInfoIsAssessedOnceFromUnknown() {
        assertNull(SecurityIncidentRules.assessProblem("UNKNOWN", "YES"));
        assertNull(SecurityIncidentRules.assessProblem("UNKNOWN", "NO"));
        assertNotNull(SecurityIncidentRules.assessProblem("UNKNOWN", "UNKNOWN"));
        assertNotNull(SecurityIncidentRules.assessProblem("YES", "NO"));
    }
    @Test void notificationDatesAreRecordedOnceAndInOrder() {
        LocalDate d = TODAY.minusDays(5);
        assertNull(SecurityIncidentRules.notifyProblem("REGULATOR", "ASSESSING", null, d, TODAY.minusDays(1), TODAY));
        assertNotNull(SecurityIncidentRules.notifyProblem("REGULATOR", "ASSESSING", TODAY, d, TODAY, TODAY));
        assertNotNull(SecurityIncidentRules.notifyProblem("SUBJECTS", "ASSESSING", null, d, d.minusDays(1), TODAY));
        assertNotNull(SecurityIncidentRules.notifyProblem("SUBJECTS", "ASSESSING", null, d, TODAY.plusDays(1), TODAY));
        assertNotNull(SecurityIncidentRules.notifyProblem("OTHER", "ASSESSING", null, d, TODAY, TODAY));
        assertNotNull(SecurityIncidentRules.notifyProblem("SUBJECTS", "ASSESSING", null, d, null, TODAY));
    }
    @Test void statusOnlyMovesForwardAndClosingNeedsANote() {
        assertNull(SecurityIncidentRules.moveProblem("ASSESSING", "CONTAINED", null));
        assertNull(SecurityIncidentRules.moveProblem("CONTAINED", "CLOSED", "Device wiped, keys rotated"));
        assertNotNull(SecurityIncidentRules.moveProblem("ASSESSING", "CLOSED", " "));
        assertNotNull(SecurityIncidentRules.moveProblem("CLOSED", "CONTAINED", "x"));
        assertNotNull(SecurityIncidentRules.moveProblem("CONTAINED", "CONTAINED", null));
        assertNotNull(SecurityIncidentRules.moveProblem("ASSESSING", "ASSESSING", null));
    }
    @Test void promptsNeverStateADeadlineOrALegalConclusion() {
        assertTrue(SecurityIncidentRules.prompt("ASSESSING", "UNKNOWN", null, null).contains("not yet recorded"));
        String p = SecurityIncidentRules.prompt("CONTAINED", "YES", null, null);
        assertTrue(p.contains("Decide with your adviser"));
        assertFalse(p.matches(".*\\d.*"));
        assertNull(SecurityIncidentRules.prompt("CONTAINED", "YES", TODAY, null));
        assertNull(SecurityIncidentRules.prompt("ASSESSING", "NO", null, null));
        assertNull(SecurityIncidentRules.prompt("CLOSED", "UNKNOWN", null, null));
    }
}
