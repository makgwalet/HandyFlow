package za.co.handyflow.platform.projects.application.internal;

import org.springframework.http.HttpStatus;
import za.co.handyflow.platform.projects.domain.enums.ProjectStatus;
import za.co.handyflow.platform.shared.HandyFlowException;

/**
 * What may still change on a project that has ended.
 * <ul>
 *   <li>Planning data (resources, phases) is frozen from COMPLETED: {@link ProjectStatus#isEditable()}.</li>
 *   <li>Site records (diaries, snags) stay open after COMPLETED, because snagging and defect closure happen after practical
 *       completion, and are frozen from CLOSED or CANCELLED.</li>
 * </ul>
 */
public final class ProjectEditRules {
    private ProjectEditRules() {}

    public static boolean planningOpen(ProjectStatus s) { return s.isEditable(); }

    public static boolean siteRecordsOpen(ProjectStatus s) { return s != ProjectStatus.CLOSED && s != ProjectStatus.CANCELLED; }

    public static void requirePlanningOpen(ProjectStatus s) {
        if (!planningOpen(s)) throw closed(s);
    }

    public static void requireSiteRecordsOpen(ProjectStatus s) {
        if (!siteRecordsOpen(s)) throw closed(s);
    }

    private static HandyFlowException closed(ProjectStatus s) {
        return new HandyFlowException("Project is " + s + " and can no longer be modified", HttpStatus.CONFLICT, "PROJECT_NOT_EDITABLE");
    }
}
