package za.co.handyflow.platform.catalogue.domain.model;

import java.util.List;

/** Pure rules for what happens to variants when their parent resumes, and what stops an item being deleted. */
public final class LifecycleRules {
    private LifecycleRules() {}

    /**
     * A variant comes back with its parent only if it went down with it, that is, it is still in the status the parent left,
     * and that status may move to active. A variant someone suspended on its own, or already discontinued, is left alone.
     */
    public static boolean resumesWithParent(CatalogueItemStatus variant, CatalogueItemStatus parentWas) {
        return variant == parentWas && parentWas != CatalogueItemStatus.ACTIVE && parentWas != CatalogueItemStatus.DRAFT && parentWas.canMoveTo(CatalogueItemStatus.ACTIVE);
    }

    /** The error to show when an item is still in use, or null when it may be deleted. */
    public static String deleteBlocker(String itemName, List<String> packages, List<String> channels) {
        return deleteBlocker(itemName, packages, channels, List.of());
    }

    /** As above, also naming open uses reported by other modules (open quotes, recurring schedules). */
    public static String deleteBlocker(String itemName, List<String> packages, List<String> channels, List<String> otherUses) {
        boolean noPackages = packages == null || packages.isEmpty(), noChannels = channels == null || channels.isEmpty(),
                noOthers = otherUses == null || otherUses.isEmpty();
        if (noPackages && noChannels && noOthers) return null;
        StringBuilder sb = new StringBuilder("'").append(itemName).append("' cannot be deleted yet.");
        if (!noPackages) sb.append(" It is part of the package").append(packages.size() == 1 ? " " : "s ").append(names(packages)).append(".");
        if (!noChannels) sb.append(" It is published on ").append(names(channels)).append(".");
        if (!noOthers) sb.append(" It is still used in ").append(names(otherUses)).append(".");
        return sb.append(" Remove it from there first, or archive it instead.").toString();
    }

    private static String names(List<String> all) {
        int shown = Math.min(3, all.size());
        String s = String.join(", ", all.subList(0, shown));
        return all.size() > shown ? s + " and " + (all.size() - shown) + " more" : s;
    }
}
