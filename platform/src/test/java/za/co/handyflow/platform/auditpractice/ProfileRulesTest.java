package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ProfileRules;

import static org.junit.jupiter.api.Assertions.*;

class ProfileRulesTest {

    @Test
    void frameworkMustBeKnownOrBlank() {
        assertNull(ProfileRules.frameworkProblem(null));
        assertNull(ProfileRules.frameworkProblem(""));
        assertNull(ProfileRules.frameworkProblem("IFRS_SME"));
        assertNotNull(ProfileRules.frameworkProblem("GAAP"));
    }

    @Test
    void yearEndNeedsBothPartsAndARealDate() {
        assertNull(ProfileRules.yearEndProblem(null, null));
        assertNull(ProfileRules.yearEndProblem(2, 29));
        assertNull(ProfileRules.yearEndProblem(12, 31));
        assertNotNull(ProfileRules.yearEndProblem(2, 30));
        assertNotNull(ProfileRules.yearEndProblem(4, 31));
        assertNotNull(ProfileRules.yearEndProblem(13, 1));
        assertNotNull(ProfileRules.yearEndProblem(3, null));
        assertNotNull(ProfileRules.yearEndProblem(null, 15));
    }

    @Test
    void firstAuditYearIsInARealRange() {
        assertNull(ProfileRules.firstAuditYearProblem(null, 2026));
        assertNull(ProfileRules.firstAuditYearProblem(2019, 2026));
        assertNull(ProfileRules.firstAuditYearProblem(2027, 2026));
        assertNotNull(ProfileRules.firstAuditYearProblem(2028, 2026));
        assertNotNull(ProfileRules.firstAuditYearProblem(1850, 2026));
    }

    @Test
    void clientProfileChecksEveryField() {
        assertNull(ProfileRules.clientProblem("IFRS", 6, 30, 2020, 2026, "Smith & Co", "123", "456", "1 Main Road"));
        assertNotNull(ProfileRules.clientProblem("X", null, null, null, 2026, null, null, null, null));
        assertNotNull(ProfileRules.clientProblem(null, null, null, null, 2026, "x".repeat(201), null, null, null));
        assertNotNull(ProfileRules.clientProblem(null, null, null, null, 2026, null, "x".repeat(41), null, null));
        assertNotNull(ProfileRules.clientProblem(null, null, null, null, 2026, null, null, null, "x".repeat(501)));
    }

    @Test
    void engagementValueWinsOverTheClientsOnlyWhenSet() {
        assertEquals(Boolean.TRUE, ProfileRules.effective(Boolean.TRUE, Boolean.FALSE));
        assertEquals(Boolean.FALSE, ProfileRules.effective(Boolean.FALSE, Boolean.TRUE));
        assertEquals(Boolean.TRUE, ProfileRules.effective(null, Boolean.TRUE));
        assertEquals("GRAP", ProfileRules.effective(null, "GRAP"));
        assertNull(ProfileRules.engagementProblem("IFRS", "ok"));
        assertNotNull(ProfileRules.engagementProblem("IFRS", "x".repeat(501)));
    }
}
