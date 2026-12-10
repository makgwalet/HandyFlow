package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.AccessLogRules;

import static org.junit.jupiter.api.Assertions.*;

class AccessLogRulesTest {
    @Test void limitDefaultsAndCaps() {
        assertEquals(100, AccessLogRules.limit(null));
        assertEquals(100, AccessLogRules.limit(0));
        assertEquals(100, AccessLogRules.limit(-5));
        assertEquals(25, AccessLogRules.limit(25));
        assertEquals(500, AccessLogRules.limit(100000));
    }
    @Test void onlyReportDownloadsCanBeReported() {
        assertNull(AccessLogRules.exportProblem("INSPECTION_REPORT"));
        assertNull(AccessLogRules.exportProblem("TIME_REPORT"));
        assertNotNull(AccessLogRules.exportProblem("WORKPAPER"));
        assertNotNull(AccessLogRules.exportProblem(null));
        assertNotNull(AccessLogRules.exportProblem("anything"));
    }
}
