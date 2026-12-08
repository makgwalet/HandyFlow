package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.SetupUsageRules;
import za.co.handyflow.platform.internalaudit.application.internal.SetupUsageRules.Step;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SetupUsageRulesTest {
    @Test
    void meterStatus() {
        assertEquals("NO_LIMIT", SetupUsageRules.meterStatus(500, null));
        assertEquals("OK", SetupUsageRules.meterStatus(79, 100));
        assertEquals("NEAR", SetupUsageRules.meterStatus(80, 100));
        assertEquals("NEAR", SetupUsageRules.meterStatus(100, 100));
        assertEquals("OVER", SetupUsageRules.meterStatus(101, 100));
    }

    @Test
    void limitsAreChecked() {
        assertNull(SetupUsageRules.limitProblem("AUDITORS", 10));
        assertNull(SetupUsageRules.limitProblem("AUDITORS", null));
        assertNotNull(SetupUsageRules.limitProblem("AUDITORS", 0));
        assertNotNull(SetupUsageRules.limitProblem("AUDITORS", 1_000_001));
        assertNotNull(SetupUsageRules.limitProblem("BOGUS", 10));
        assertNotNull(SetupUsageRules.limitProblem(null, 10));
    }

    @Test
    void progressCountsRequiredStepsAndPointsAtTheFirstOpenOne() {
        var p = SetupUsageRules.progress(List.of(new Step("A", true, true), new Step("B", false, false), new Step("C", true, false), new Step("D", true, false), new Step("E", false, true)));
        assertEquals(3, p.required()); assertEquals(1, p.requiredDone()); assertEquals(2, p.optional()); assertEquals(1, p.optionalDone());
        assertEquals(33, p.percent()); assertEquals("C", p.nextKey());
        var all = SetupUsageRules.progress(List.of(new Step("A", true, true)));
        assertEquals(100, all.percent()); assertNull(all.nextKey());
        assertEquals(100, SetupUsageRules.progress(List.of()).percent());
    }

    @Test
    void migrationAllowsTheSameMetersAsTheRules() throws Exception {
        String sql = java.nio.file.Files.readString(java.nio.file.Path.of("src/main/resources/db/migration/V1141__audit_usage_limits.sql"));
        for (String m : SetupUsageRules.METERS) assertTrue(sql.contains("'" + m + "'"), m);
    }
}
