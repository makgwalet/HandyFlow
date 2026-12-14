package za.co.handyflow.platform.projects.application.internal;

import za.co.handyflow.platform.projects.dto.ActivityItem;

import java.util.List;
import java.util.Set;

/** The activity feed carries rand amounts (budget changes, change orders, progress claims, subcontracts). People without cost access must not see those lines, and rand amounts typed into the free text of the other lines are masked. */
public final class ActivityCostRules {
    private ActivityCostRules() {}

    static final Set<String> COST_KINDS = Set.of("BUDGET", "CHANGE_ORDER", "CLAIM", "SUBCONTRACT");

    public static List<ActivityItem> forViewer(List<ActivityItem> items, boolean mayViewCost) {
        if (mayViewCost) return items;
        return items.stream().filter(i -> i.kind() == null || !COST_KINDS.contains(i.kind()))
                .map(i -> new ActivityItem(i.kind(), MoneyTextRules.mask(i.summary()), MoneyTextRules.mask(i.detail()), i.actorName(), i.at(), i.refId()))
                .toList();
    }
}
