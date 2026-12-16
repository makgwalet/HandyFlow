package za.co.handyflow.platform.pos.application.internal;

import java.util.regex.Pattern;

/** The till rules in one place, with no database or framework, so they can be tested alone (design: POS_TILLS_DESIGN.md). */
final class PosTillRules {

    private static final Pattern CODE = Pattern.compile("[A-Z0-9-]{1,20}");

    private PosTillRules() {}

    /** Upper-cases and trims; returns null if the result is not 1 to 20 letters, digits or dashes. */
    static String normaliseCode(String raw) {
        if (raw == null) return null;
        String c = raw.trim().toUpperCase(java.util.Locale.ROOT);
        return CODE.matcher(c).matches() ? c : null;
    }

    /** A trimmed name of 1 to 100 characters, or null. */
    static String normaliseName(String raw) {
        if (raw == null) return null;
        String n = raw.trim();
        return n.isEmpty() || n.length() > 100 ? null : n;
    }

    /** Null when allowed, otherwise the reason. */
    static String cannotTurnOn(long openSessions, long activeTills) {
        if (openSessions > 0) return "Close the open cash session before turning on several tills.";
        if (activeTills < 1)  return "Add at least one till first.";
        return null;
    }

    static String cannotTurnOff(boolean anyOpenTillSession) {
        return anyOpenTillSession ? "Close every till's cash session before turning off several tills." : null;
    }

    static String cannotRetire(boolean openSessionOnTill) {
        return openSessionOnTill ? "This till has an open cash session. Close it first." : null;
    }

    /** The opener, or anyone with POS_MANAGE or POS_ADMIN, may trade on a till session. */
    static boolean mayUseSession(java.util.UUID opener, java.util.UUID user, boolean manager) {
        return manager || (opener != null && opener.equals(user));
    }
}
