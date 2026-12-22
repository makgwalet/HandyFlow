package za.co.handyflow.platform.hr.domain.model;

import java.util.Map;
import java.util.UUID;

/**
 * Which person a pay run point is about. A point that starts "Name (number): " belongs to the person with exactly that label on the run; any other point,
 * and a label that no one on the run has, belongs to the run. The text of a point is never changed. Pure.
 */
public final class PayRunPointRules {

    private PayRunPointRules() {}

    /** The person the point is about, or null when it is about the whole run. */
    public static UUID employeeFor(String point, Map<String, UUID> labels) {
        if (point == null || labels == null) return null;
        int at = point.indexOf("): ");
        if (at < 0) return null;
        return labels.get(point.substring(0, at + 1));
    }

    /** The point without the person's label, as shown under that person. */
    public static String withoutLabel(String point) {
        int at = point == null ? -1 : point.indexOf("): ");
        return at < 0 ? point : point.substring(at + 3);
    }

    /** The label used in the points for one person. */
    public static String label(String fullName, String employeeNumber) { return fullName + " (" + employeeNumber + ")"; }
}
