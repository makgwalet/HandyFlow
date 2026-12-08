package za.co.handyflow.platform.fleet.domain.model;

import java.util.List;

/**
 * A vehicle with an open CRITICAL (safety) defect must not be sent out. The block lasts while the defect is OPEN or IN_PROGRESS; resolving it
 * (repair done) or dismissing it with a note (a competent person confirmed it does not affect safe operation) lifts it.
 */
public final class DefectRules {
    private DefectRules() {}

    public static boolean blocks(FleetIssue i) {
        return i.getSeverity() == IssueSeverity.CRITICAL && IssueStatus.ACTIVE.contains(i.getStatus());
    }

    /** Null when the vehicle may go out; otherwise why not, naming the defects. */
    public static String problem(List<FleetIssue> issuesOnVehicle) {
        List<String> titles = issuesOnVehicle.stream().filter(DefectRules::blocks).map(FleetIssue::getTitle).toList();
        if (titles.isEmpty()) return null;
        return "This vehicle has an open safety defect (" + String.join("; ", titles)
                + "). Repair it, or have it confirmed as not affecting safe operation and dismissed, before sending the vehicle out.";
    }
}
