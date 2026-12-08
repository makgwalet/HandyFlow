package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.FieldworkGateRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class FieldworkGateRulesTest {
    @Test
    void onlyPlanningIsHeldBackAndOnlyWhenOn() {
        assertNull(FieldworkGateRules.problem(false, "PLANNING"));
        assertNotNull(FieldworkGateRules.problem(true, "PLANNING"));
        for (String s : new String[]{"FIELDWORK", "REPORTING", "CLOSED"}) assertNull(FieldworkGateRules.problem(true, s));
    }

    @Test
    void theThreeWriteRoutesCallTheGate() throws IOException {
        String s = Files.readString(Path.of("src/main/java/za/co/handyflow/platform/internalaudit/api/InternalAuditController.java"));
        for (String m : new String[]{"uploadWorkpaperFile", "createSamplingPlan", "createFinding"}) {
            int i = s.indexOf(" " + m + "(");
            assertTrue(i > 0, m);
            int next = s.indexOf("@PostMapping", i);
            int gateAt = s.indexOf("gate.requireStarted(id)", i);
            assertTrue(gateAt > 0 && (next < 0 || gateAt < next), m + " has no gate");
        }
        assertEquals(3, s.split("gate\\.requireStarted\\(", -1).length - 1);
    }

    @Test
    void migrationIsOffByDefault() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V1138__audit_fieldwork_gate.sql"));
        assertTrue(sql.contains("DEFAULT FALSE") && sql.contains("IF NOT EXISTS"));
    }
}
