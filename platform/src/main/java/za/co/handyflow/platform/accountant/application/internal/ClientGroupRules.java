package za.co.handyflow.platform.accountant.application.internal;

import java.util.Collection;

/** Naming rules for client groups. Pure, so it is tested without Spring. */
public final class ClientGroupRules {
    private ClientGroupRules() {}

    public static final int MAX_NAME = 120;
    public static final int MAX_NOTES = 500;

    /** Null when the name is acceptable; {@code otherNames} are the names of the other groups in the practice. */
    public static String nameProblem(String name, Collection<String> otherNames) {
        if (name == null || name.trim().isEmpty()) return "Give the group a name";
        String n = name.trim();
        if (n.length() > MAX_NAME) return "Keep the name to " + MAX_NAME + " characters";
        for (String o : otherNames)
            if (o != null && o.trim().equalsIgnoreCase(n)) return "A group called \"" + o.trim() + "\" already exists";
        return null;
    }

    public static String notesProblem(String notes) {
        return notes != null && notes.length() > MAX_NOTES ? "Keep the notes to " + MAX_NOTES + " characters" : null;
    }

    /** A group can be deleted only when no client belongs to it, whether or not the caller can see that client. */
    public static String deleteProblem(long members) {
        return members > 0
                ? "This group still has " + members + (members == 1 ? " client" : " clients") + ". Move them out of the group first"
                : null;
    }
}
