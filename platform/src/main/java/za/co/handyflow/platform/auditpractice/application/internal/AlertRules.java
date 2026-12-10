package za.co.handyflow.platform.auditpractice.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;

/** When a file-assembly or retention reminder applies, how often it repeats, and the text of the digest email. Planning labels only; the firm confirms the rules. */
public final class AlertRules {
    private AlertRules() {}

    public static final int DUE_SOON_DAYS = 14;
    public static final int RETENTION_NOTICE_DAYS = 90;
    public static final int REPEAT_DAYS = 7;

    public record Alert(String kind, String reference, String name, String text) {}

    public static List<Alert> evaluate(String reference, String name, LocalDate reportIssued, LocalDate assembledOn, LocalDate retentionUntil, LocalDate today) {
        List<Alert> out = new ArrayList<>();
        if (reportIssued != null && assembledOn == null) {
            LocalDate due = FileAssemblyRules.dueDate(reportIssued);
            long left = ChronoUnit.DAYS.between(today, due);
            if (left < 0) out.add(new Alert("ASSEMBLY_OVERDUE", reference, name, "File not yet recorded as assembled; it was due " + due + " (" + (-left) + " days ago)."));
            else if (left <= DUE_SOON_DAYS) out.add(new Alert("ASSEMBLY_DUE_SOON", reference, name, "File must be recorded as assembled by " + due + " (" + left + " days left)."));
        }
        if (retentionUntil != null) {
            long left = ChronoUnit.DAYS.between(today, retentionUntil);
            if (left < 0) out.add(new Alert("RETENTION_ENDING", reference, name, "The retention date " + retentionUntil + " has passed. Check the rules and your policy before anything is disposed of; nothing is deleted automatically."));
            else if (left <= RETENTION_NOTICE_DAYS) out.add(new Alert("RETENTION_ENDING", reference, name, "Retention runs until " + retentionUntil + " (" + left + " days). Extend it if the file must be kept longer."));
        }
        return out;
    }

    /** True when the same reminder has not been sent in the last {@link #REPEAT_DAYS} days. */
    public static boolean due(LocalDate lastSent, LocalDate today) {
        return lastSent == null || ChronoUnit.DAYS.between(lastSent, today) >= REPEAT_DAYS;
    }

    public static String escape(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    public static String digestHtml(List<Alert> alerts) {
        StringBuilder b = new StringBuilder("<p>These engagement files need attention:</p><ul>");
        for (Alert a : alerts) b.append("<li><strong>").append(escape(a.reference())).append("</strong> ").append(escape(a.name())).append(": ").append(escape(a.text())).append("</li>");
        b.append("</ul><p>The 60-day and five-year figures are planning labels from the IRBA file-assembly rule. Confirm them with your technical partner. This reminder repeats weekly while the situation lasts.</p>");
        return b.toString();
    }
}
