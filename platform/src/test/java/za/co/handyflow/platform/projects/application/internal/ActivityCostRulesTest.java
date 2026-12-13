package za.co.handyflow.platform.projects.application.internal;

import za.co.handyflow.platform.projects.dto.ActivityItem;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ActivityCostRulesTest {
    private static ActivityItem i(String k) { return new ActivityItem(k, "x", null, "a", Instant.EPOCH, null); }

    @org.junit.jupiter.api.Test
    void hidesMoneyLinesWithoutCostAccess() {
        List<ActivityItem> all = List.of(i("RFI"), i("BUDGET"), i("CHANGE_ORDER"), i("ISSUE"));
        assertEquals(2, ActivityCostRules.forViewer(all, false).size());
        assertEquals(4, ActivityCostRules.forViewer(all, true).size());
    }

    @org.junit.jupiter.api.Test
    void hidesClaimsAndSubcontractsButKeepsSafety() {
        List<ActivityItem> all = List.of(i("CLAIM"), i("SUBCONTRACT"), i("SAFETY"), i("RFI"));
        List<ActivityItem> shown = ActivityCostRules.forViewer(all, false);
        assertEquals(2, shown.size());
        assertEquals("SAFETY", shown.get(0).kind());
        assertEquals(4, ActivityCostRules.forViewer(all, true).size());
    }
}
