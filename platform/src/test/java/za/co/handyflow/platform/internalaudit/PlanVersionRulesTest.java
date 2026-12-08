package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.PlanVersionRules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlanVersionRulesTest {
    static Map<String, Object> e(String id, String area, Integer q, String status, String why) {
        Map<String, Object> m = new HashMap<>();
        m.put("entryId", id); m.put("area", area); m.put("quarter", q); m.put("status", status); m.put("rationale", why);
        return m;
    }

    @Test
    void identicalSnapshotsDifferInNothing() {
        var a = List.of(e("1", "Payroll", 2, "PLANNED", "Risk"));
        assertTrue(PlanVersionRules.compare(a, a).isEmpty());
    }

    @Test
    void reportsAChangedQuarterAndStatus() {
        var before = List.of(e("1", "Payroll", 2, "PLANNED", "Risk"));
        var after = List.of(e("1", "Payroll", 3, "DEFERRED", "Risk"));
        assertEquals(List.of("Payroll: quarter: 2 → 3; status: PLANNED → DEFERRED"), PlanVersionRules.compare(before, after));
    }

    @Test
    void reportsAnAddedArea() {
        var before = List.of(e("1", "Payroll", 2, "PLANNED", null));
        var after = List.of(e("1", "Payroll", 2, "PLANNED", null), e("2", "Treasury", 4, "PLANNED", null));
        assertEquals(List.of("Treasury: added for quarter 4"), PlanVersionRules.compare(before, after));
        assertEquals(List.of("Treasury: added"), PlanVersionRules.compare(before, List.of(e("1", "Payroll", 2, "PLANNED", null), e("2", "Treasury", null, "PLANNED", null))));
    }

    @Test
    void reportsAnAreaNoLongerInThePlan() {
        var before = List.of(e("1", "Payroll", 2, "PLANNED", null), e("2", "Treasury", 4, "PLANNED", null));
        assertEquals(List.of("Treasury: no longer in the plan"), PlanVersionRules.compare(before, List.of(e("1", "Payroll", 2, "PLANNED", null))));
    }

    @Test
    void aBlankRationaleReadsAsNone() {
        var before = List.of(e("1", "Payroll", 2, "PLANNED", null));
        var after = List.of(e("1", "Payroll", 2, "PLANNED", "Board request"));
        assertEquals(List.of("Payroll: rationale: none → Board request"), PlanVersionRules.compare(before, after));
    }
}
