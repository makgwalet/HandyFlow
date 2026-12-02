package za.co.handyflow.platform.admin.application.internal;

import java.util.Set;

/** The platform-inbox rules that need no database: who is eligible, what a valid reason or escalation looks like. */
public final class PlatformInboxRules {

    private PlatformInboxRules() {}

    /** Roles that may work tickets. FINANCE and READ_ONLY staff never see a company's support conversation. */
    public static final Set<String> SUPPORT_ROLES = Set.of("SUPERADMIN", "SUPPORT");
    public static final Set<String> ESCALATION_LEVELS = Set.of("TIER2", "ENGINEERING");
    public static final int MIN_REASON = 10, MAX_REASON = 1000, MAX_NOTE = 10000;

    /** The role comes from the admin's own record, never from the token. */
    public static boolean roleMaySupport(String role) {
        return role != null && SUPPORT_ROLES.contains(role);
    }

    public static boolean mayManageGrants(String role) {
        return "SUPERADMIN".equals(role);
    }

    /** A reason is required before a company's file is opened; it is stored with the access record. */
    public static String cleanReason(String reason) {
        String r = reason == null ? "" : reason.strip();
        if (r.length() < MIN_REASON) return null;
        return r.length() > MAX_REASON ? r.substring(0, MAX_REASON) : r;
    }

    public static String cleanEscalationLevel(String level) {
        String l = level == null ? "" : level.strip().toUpperCase();
        return ESCALATION_LEVELS.contains(l) ? l : null;
    }

    /** "me", "unassigned" or an admin id; anything else means no assignment filter. */
    public static String assignedFilter(String raw) {
        if (raw == null || raw.isBlank()) return null;
        String v = raw.strip().toLowerCase();
        if (v.equals("me") || v.equals("unassigned")) return v;
        try { java.util.UUID.fromString(v); return v; } catch (IllegalArgumentException e) { return null; }
    }

    public static String cleanNote(String body) {
        String b = body == null ? "" : body.strip();
        return b.isEmpty() || b.length() > MAX_NOTE ? null : b;
    }
}
