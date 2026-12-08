package za.co.handyflow.platform.internalaudit.application.internal;

import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Text;

import java.time.LocalDate;

/** Wording for committee alerts (meeting scheduled, report added to a pack, question raised and answered). Pure logic, no database. */
public final class CommitteeMessages {
    private CommitteeMessages() {}

    public static Text scheduled(String meetingTitle, LocalDate date) {
        return new Text("Audit committee meeting scheduled", clip(meetingTitle, 160) + " on " + date + ".");
    }

    public static Text packAdded(String meetingTitle, LocalDate date, String reportTitle) {
        return new Text("Report added to the committee pack", clip(reportTitle, 160) + " is now in the pack for " + clip(meetingTitle, 120) + " on " + date + ".");
    }

    public static Text question(String asker, String reportTitle, String question) {
        return new Text("Committee question waiting for an answer", clip(asker, 80) + " asked about " + clip(reportTitle, 120) + ": " + clip(question, 240));
    }

    public static Text answered(String reportTitle, String answer) {
        return new Text("Your committee question was answered", "About " + clip(reportTitle, 120) + ": " + clip(answer, 240));
    }

    static String clip(String s, int max) {
        String t = s == null ? "" : s.trim();
        return t.length() <= max ? t : t.substring(0, max - 1) + "…";
    }
}
