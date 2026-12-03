package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.PlanChangeRules;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class PlanChangeRulesTest {
    @Test void aClosedPlanCannotChange() {
        assertNotNull(PlanChangeRules.lockProblem("CLOSED"));
        for (String s : List.of("DRAFT", "APPROVED", "ACTIVE")) assertNull(PlanChangeRules.lockProblem(s));
    }

    @Test void draftNeedsNoReason() {
        assertNull(PlanChangeRules.reasonProblem("DRAFT", null));
        assertNull(PlanChangeRules.reasonProblem("DRAFT", ""));
    }

    @Test void approvedAndActiveNeedAReasonOfTenToThreeHundred() {
        for (String s : List.of("APPROVED", "ACTIVE")) {
            assertNotNull(PlanChangeRules.reasonProblem(s, null));
            assertNotNull(PlanChangeRules.reasonProblem(s, "   "));
            assertNotNull(PlanChangeRules.reasonProblem(s, "too short"));
            assertNotNull(PlanChangeRules.reasonProblem(s, "x".repeat(301)));
            assertNull(PlanChangeRules.reasonProblem(s, "Board asked for an earlier review"));
            assertNull(PlanChangeRules.reasonProblem(s, "  " + "x".repeat(10) + "  "));
            assertNull(PlanChangeRules.reasonProblem(s, "x".repeat(300)));
        }
    }

    @Test void entriesCanOnlyBeRemovedFromADraft() {
        assertNull(PlanChangeRules.removeProblem("DRAFT"));
        assertNotNull(PlanChangeRules.removeProblem("APPROVED"));
        assertNotNull(PlanChangeRules.removeProblem("ACTIVE"));
    }

    @Test void statusAndQuarterAreChecked() {
        assertNull(PlanChangeRules.statusProblem(null));
        assertNull(PlanChangeRules.statusProblem("DEFERRED"));
        assertNotNull(PlanChangeRules.statusProblem("CANCELLED"));
        assertNull(PlanChangeRules.quarterProblem(null));
        assertNull(PlanChangeRules.quarterProblem(4));
        assertNotNull(PlanChangeRules.quarterProblem(0));
        assertNotNull(PlanChangeRules.quarterProblem(5));
    }

    @Test void summaryListsOnlyWhatChanged() {
        List<String> order = List.of("quarter", "rationale", "status");
        Map<String, Object> before = new HashMap<>(), after = new HashMap<>();
        before.put("quarter", 2); before.put("rationale", "Regulator request"); before.put("status", "PLANNED");
        after.put("quarter", 3); after.put("rationale", "Regulator request"); after.put("status", "DEFERRED");
        assertEquals(List.of("quarter", "status"), PlanChangeRules.changedFields(before, after, order));
        assertEquals("quarter: 2 → 3; status: PLANNED → DEFERRED", PlanChangeRules.summary(before, after, order));
    }

    @Test void nothingChangedGivesAnEmptySummary() {
        Map<String, Object> same = new HashMap<>();
        same.put("quarter", 1); same.put("rationale", null);
        assertEquals("", PlanChangeRules.summary(same, new HashMap<>(same), List.of("quarter", "rationale")));
    }

    @Test void emptyValuesReadAsNone() {
        Map<String, Object> before = new HashMap<>(), after = new HashMap<>();
        before.put("quarter", null); after.put("quarter", 2);
        assertEquals("quarter: none → 2", PlanChangeRules.summary(before, after, List.of("quarter")));
        before.put("rationale", ""); after.put("rationale", "x");
        assertEquals("rationale: none → x", PlanChangeRules.summary(before, after, List.of("rationale")));
    }
}
