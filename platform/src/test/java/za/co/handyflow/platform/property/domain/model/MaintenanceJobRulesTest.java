package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import static org.junit.jupiter.api.Assertions.*;

class MaintenanceJobRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void stepsFollowTheOrder() {
        assertTrue(MaintenanceJobRules.canMove("QUOTING", "QUOTED"));
        assertTrue(MaintenanceJobRules.canMove("QUOTED", "APPROVED"));
        assertFalse(MaintenanceJobRules.canMove("QUOTING", "APPROVED"));
        assertFalse(MaintenanceJobRules.canMove("COMPLETED", "CANCELLED"));
        assertFalse(MaintenanceJobRules.canMove("CANCELLED", "QUOTED"));
    }
    @Test void withinLimitNeedsALimit() {
        assertTrue(MaintenanceJobRules.withinLimit(d("1500"), d("2000")));
        assertTrue(MaintenanceJobRules.withinLimit(d("2000"), d("2000")));
        assertFalse(MaintenanceJobRules.withinLimit(d("2000.01"), d("2000")));
        assertFalse(MaintenanceJobRules.withinLimit(d("10"), null));
    }
    @Test void withinLimitAnyoneCanApprove() {
        assertNull(MaintenanceJobRules.approvalProblem(d("1500"), d("2000"), false, "u1", "u1"));
    }
    @Test void aboveLimitNeedsAnApproverWhoIsNotTheAppointer() {
        assertNotNull(MaintenanceJobRules.approvalProblem(d("3000"), d("2000"), false, "u1", "u2"));
        assertNotNull(MaintenanceJobRules.approvalProblem(d("3000"), d("2000"), true, "u1", "u1"));
        assertNull(MaintenanceJobRules.approvalProblem(d("3000"), d("2000"), true, "u1", "u2"));
    }
    @Test void noLimitSetMeansApproverNeeded() {
        assertNotNull(MaintenanceJobRules.approvalProblem(d("100"), null, false, "u1", "u2"));
        assertNull(MaintenanceJobRules.approvalProblem(d("100"), null, true, "u1", "u2"));
    }
    @Test void overrunAllowsTenPercentUpToFiveHundred() {
        assertFalse(MaintenanceJobRules.overrunNeedsApproval(d("1000"), d("1100")));   // exactly 10%
        assertTrue(MaintenanceJobRules.overrunNeedsApproval(d("1000"), d("1100.01")));
        assertFalse(MaintenanceJobRules.overrunNeedsApproval(d("1000"), d("900")));
        assertFalse(MaintenanceJobRules.overrunNeedsApproval(d("10000"), d("10500")));  // 5% and exactly R500
        assertTrue(MaintenanceJobRules.overrunNeedsApproval(d("10000"), d("10500.01"))); // capped at R500
    }
    @Test void rechargeRules() {
        assertNotNull(MaintenanceJobRules.rechargeProblem("OWNER", true, false, "APPROVED"));
        assertNotNull(MaintenanceJobRules.rechargeProblem("OWNER", true, true, "COMPLETED"));
        assertNotNull(MaintenanceJobRules.rechargeProblem("OWNER", false, false, "COMPLETED"));
        assertNotNull(MaintenanceJobRules.rechargeProblem("BANK", true, false, "COMPLETED"));
        assertNull(MaintenanceJobRules.rechargeProblem("TENANT", false, false, "COMPLETED"));
        assertNull(MaintenanceJobRules.rechargeProblem("OWNER", true, false, "COMPLETED"));
    }
}
