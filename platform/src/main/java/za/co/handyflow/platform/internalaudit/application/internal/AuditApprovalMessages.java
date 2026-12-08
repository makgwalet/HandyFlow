package za.co.handyflow.platform.internalaudit.application.internal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * Wording and recipient rules for the alerts about audit approvals (patch 0397). Pure logic, no database.
 * An approver is told when a request waits for them; the person who asked is told how it was decided. Nobody is alerted about their own action.
 */
public final class AuditApprovalMessages {
    private AuditApprovalMessages() {}

    public enum Kind {
        EXTENSION("Due-date extension"), RISK_RATING("Risk rating change"), PLAN_CHANGE("Annual plan change"), RISK_ACCEPTANCE("Risk acceptance"), ENGAGEMENT_START("Engagement start");
        public final String label;
        Kind(String label) { this.label = label; }
    }

    public record Text(String title, String message) {}

    public static Text requested(Kind kind, String subject, String reason) {
        return new Text(kind.label + " waiting for your approval", clip(subject, 160) + (blank(reason) ? "" : ". Reason: " + clip(reason, 240)));
    }

    public static Text decided(Kind kind, String subject, boolean approved, String note) {
        return new Text(kind.label + (approved ? " approved" : " rejected"), clip(subject, 160) + (blank(note) ? "" : ". Note: " + clip(note, 240)));
    }

    /** The ids without the one who acted, each once, in order. */
    public static List<UUID> without(Collection<UUID> ids, UUID actor) {
        List<UUID> out = new ArrayList<>();
        for (UUID id : ids) if (id != null && !id.equals(actor) && !out.contains(id)) out.add(id);
        return out;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }

    private static String clip(String s, int max) {
        String t = s == null ? "" : s.trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }
}
