package za.co.handyflow.platform.complianceservices.application.internal;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.List;

import static za.co.handyflow.platform.complianceservices.application.internal.CsDocumentHtml.*;

/** One branded page of where a client stands: registrations and when they expire, what is due soon or late, and what the practice is still waiting for. */
final class CsStatusReportHtml {
    private CsStatusReportHtml() {}

    static final int EXPIRY_WARN_DAYS = 60;
    static final int LOOKAHEAD_DAYS = 90;

    record Registration(String authority, String type, String number, String status, LocalDate expiry) {}
    record Deadline(String description, LocalDate due) {}
    record Request(String title, LocalDate due) {}

    /** "Expired", "Expires in 12 days" or "No expiry", by the report date. */
    static String expiryText(LocalDate expiry, LocalDate today) {
        if (expiry == null) return "No expiry";
        long d = ChronoUnit.DAYS.between(today, expiry);
        if (d < 0) return "Expired " + dateShort(expiry);
        if (d == 0) return "Expires today";
        if (d <= EXPIRY_WARN_DAYS) return "Expires " + dateShort(expiry) + " (" + d + (d == 1 ? " day" : " days") + ")";
        return "Valid to " + dateShort(expiry);
    }

    static String expiryClass(LocalDate expiry, LocalDate today) {
        if (expiry == null) return "grey";
        long d = ChronoUnit.DAYS.between(today, expiry);
        return d < 0 ? "bad" : d <= EXPIRY_WARN_DAYS ? "warn" : "ok";
    }

    static String dueText(LocalDate due, LocalDate today) {
        long d = ChronoUnit.DAYS.between(today, due);
        if (d < 0) return "Late by " + (-d) + (d == -1 ? " day" : " days");
        if (d == 0) return "Due today";
        return "In " + d + (d == 1 ? " day" : " days");
    }

    static String html(String clientName, String clientReg, LocalDate today, List<Registration> regs, List<Deadline> deadlines, List<Request> requests) {
        long late = deadlines.stream().filter(x -> x.due().isBefore(today)).count();
        long expiring = regs.stream().filter(r -> r.expiry() != null && !r.expiry().isAfter(today.plusDays(EXPIRY_WARN_DAYS))).count();
        StringBuilder b = new StringBuilder(4096);
        b.append("<table class=\"grid\"><tr>").append(kv("Client", clientName)).append(kv("As at", date(today))).append("</tr><tr>")
         .append(kv("Registration number", clientReg)).append(kv("Needs attention", late + " late deadline(s), " + expiring + " registration(s) expired or expiring, " + requests.size() + " document(s) outstanding")).append("</tr></table>");

        b.append("<h2>Registrations</h2>");
        if (regs.isEmpty()) b.append("<p class=\"muted\">No registrations are recorded yet.</p>");
        else {
            b.append("<table class=\"t\"><tr><th>Authority</th><th>Registration</th><th>Number</th><th>Standing</th></tr>");
            for (Registration r : regs) b.append("<tr>").append(cell(r.authority(), null)).append(cell(nice(r.type()), null)).append(cell(nvl(r.number()), null))
                    .append("<td class=\"").append(expiryClass(r.expiry(), today)).append("\">").append(e(expiryText(r.expiry(), today))).append("</td></tr>");
            b.append("</table>");
        }

        b.append("<h2>Deadlines: late, and the next ").append(LOOKAHEAD_DAYS).append(" days</h2>");
        if (deadlines.isEmpty()) b.append("<p class=\"muted\">Nothing is due in this period.</p>");
        else {
            b.append("<table class=\"t\"><tr><th>Deadline</th><th>Due</th><th>When</th></tr>");
            for (Deadline d : deadlines) b.append("<tr>").append(cell(d.description(), null)).append(cell(dateShort(d.due()), null))
                    .append("<td class=\"").append(d.due().isBefore(today) ? "bad" : "grey").append("\">").append(e(dueText(d.due(), today))).append("</td></tr>");
            b.append("</table>");
        }

        b.append("<h2>Documents we are waiting for</h2>");
        if (requests.isEmpty()) b.append("<p class=\"muted\">Nothing is outstanding. Thank you.</p>");
        else {
            b.append("<table class=\"t\"><tr><th>Document</th><th>Asked by</th></tr>");
            for (Request r : requests) b.append("<tr>").append(cell(r.title(), null))
                    .append("<td class=\"").append(r.due() != null && r.due().isBefore(today) ? "bad" : "grey").append("\">").append(e(r.due() == null ? "No date set" : dateShort(r.due()))).append("</td></tr>");
            b.append("</table>");
        }
        b.append("<div class=\"note\">This is a summary of what the practice holds at the date above. If something looks wrong, please tell us.</div>");
        return b.toString();
    }
}
