package za.co.handyflow.platform.debtcollection.application.internal;

import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Which collection cases a member of staff can work on (team scope). Pure, so it is tested without Spring. */
public final class CaseScopeRules {

    private CaseScopeRules() {}

    private static final String UUID_RE = "([0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12})";
    private static final Pattern CASE_URL = Pattern.compile("^/api/v1/debtcollection/cases/" + UUID_RE + "(?:/.*)?$");

    /** Visible when the person sees all teams, the case has no team, it belongs to one of their teams, or it is assigned to them. */
    public static boolean canAccess(boolean seesAll, Set<UUID> myTeams, UUID userId, UUID caseTeamId, UUID assignedToUserId) {
        if (seesAll || caseTeamId == null) return true;
        if (myTeams != null && myTeams.contains(caseTeamId)) return true;
        return userId != null && userId.equals(assignedToUserId);
    }

    /** The case id named in a URL like /cases/{id}/..., or null (so /cases/count and /cases/outstanding-invoices pass). */
    public static UUID caseIdIn(String path) {
        Matcher m = CASE_URL.matcher(path);
        return m.matches() ? UUID.fromString(m.group(1)) : null;
    }

    public static String teamNameProblem(String name) {
        if (name == null || name.isBlank()) return "Give the team a name";
        if (name.trim().length() > 100) return "Team name can be at most 100 characters";
        return null;
    }

    public static String denied() {
        return "This case belongs to a team you are not in. Ask a manager to add you to the team or assign the case to you.";
    }
}
