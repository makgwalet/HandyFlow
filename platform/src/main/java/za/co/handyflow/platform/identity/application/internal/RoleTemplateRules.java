package za.co.handyflow.platform.identity.application.internal;

import java.util.Locale;
import java.util.Set;

/** Decisions about starting roles and role names. Pure. */
public final class RoleTemplateRules {

    private RoleTemplateRules() {}

    /** The administrator role is the owner's: it is never created, renamed, cloned over or removed from here. */
    public static final String ADMIN = "ADMIN";
    public static final int MAX_NAME = 100;

    public enum Action { CREATE, ALREADY_SEEDED, NAME_TAKEN }

    /**
     * What to do for one starting role in one company. A company that has been offered the template before is never offered it again,
     * even if it has since deleted or renamed the role. A company that already has a role of that name keeps it untouched.
     */
    public static Action decide(boolean alreadySeeded, boolean nameTaken) {
        if (alreadySeeded) return Action.ALREADY_SEEDED;
        return nameTaken ? Action.NAME_TAKEN : Action.CREATE;
    }

    /** Role names are stored in capitals with single spaces, the way existing roles are. Null when there is nothing usable. */
    public static String normalise(String raw) {
        if (raw == null) return null;
        String s = raw.trim().replaceAll("\\s+", " ").toUpperCase(Locale.ROOT);
        return s.isEmpty() ? null : s;
    }

    /** What is wrong with a role name, for the person typing it; null when it is fine. */
    public static String nameProblem(String raw) {
        String s = normalise(raw);
        if (s == null) return "Give the role a name.";
        if (s.length() > MAX_NAME) return "A role name can be at most " + MAX_NAME + " characters.";
        if (ADMIN.equals(s)) return "ADMIN is reserved for the company's administrator role.";
        return null;
    }

    /** "PRODUCER" becomes "PRODUCER COPY", then "PRODUCER COPY 2", and so on, skipping names already taken. */
    public static String copyName(String base, Set<String> taken) {
        String stem = normalise(base) + " COPY";
        if (stem.length() > MAX_NAME - 3) stem = stem.substring(0, MAX_NAME - 3);
        String candidate = stem;
        for (int n = 2; taken.contains(candidate); n++) candidate = stem + " " + n;
        return candidate;
    }
}
