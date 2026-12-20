package za.co.handyflow.platform.property.application.internal;

/** Property-specific email wording (the shared portal invite is written for accountants). */
public final class PropertyEmailText {
    private PropertyEmailText() {}

    public static String inviteSubject(String landlordName) {
        String who = landlordName == null || landlordName.isBlank() ? "your landlord" : landlordName.trim();
        return who + " has invited you to your tenant portal";
    }

    /** Inline-styled HTML; every typed value is escaped. {@code url} must be absolute. */
    public static String portalInvite(String lesseeName, String landlordName, String propertyName, String unitNumber, String url) {
        String who = landlordName == null || landlordName.isBlank() ? "Your landlord" : landlordName.trim();
        String place = (propertyName == null || propertyName.isBlank()) ? "" : (" for <strong>" + e(propertyName)
                + (unitNumber == null || unitNumber.isBlank() ? "" : ", unit " + e(unitNumber)) + "</strong>");
        return "<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:15px;color:#0F172A;max-width:560px;\">"
                + "<p>Dear <strong>" + e(lesseeName) + "</strong>,</p>"
                + "<p><strong>" + e(who) + "</strong> has invited you to the tenant portal" + place
                + ", where you can see your lease, your rent and what has been paid, and the inspection reports for your own lease.</p>"
                + "<p style=\"text-align:center;margin:24px 0;\"><a href=\"" + e(url)
                + "\" style=\"background:#0D9488;color:#ffffff;padding:12px 22px;border-radius:8px;text-decoration:none;font-weight:bold;\">"
                + "Accept the invite and set up your sign-in</a></p>"
                + "<p style=\"color:#64748B;font-size:13px;\">The link works for 7 days. If you already have a HandyFlow portal sign-in, use the same password on the page. "
                + "If you were not expecting this, you can ignore this email.</p></div>";
    }


    // ── PR-5: reminders, covers and the weekly digest ───────────────────────

    private static String shell(String inner, String landlord, String contact) {
        return "<div style=\"font-family:Arial,Helvetica,sans-serif;font-size:15px;color:#0F172A;max-width:560px;\">" + inner
                + "<p style=\"color:#64748B;font-size:13px;margin-top:24px;\">" + e(landlord == null || landlord.isBlank() ? "Your landlord" : landlord)
                + (contact == null || contact.isBlank() ? "" : "<br/>" + e(contact)) + "</p></div>";
    }

    public static String reminderSubject(String tone, String landlord) {
        String who = landlord == null || landlord.isBlank() ? "" : " - " + landlord.trim();
        return switch (tone) {
            case "FINAL" -> "Final reminder: rent overdue" + who;
            case "FIRM" -> "Reminder: rent is overdue" + who;
            default -> "A friendly reminder about your rent" + who;
        };
    }

    /** owing and the lines are already formatted money and text. bankLine may be null. */
    public static String reminder(String tone, String lessee, String landlord, String contact, String owing, long daysLate,
                                  java.util.List<String> lines, String bankLine, String reference) {
        String open = switch (tone) {
            case "FINAL" -> "This is our final reminder. <strong>" + e(owing) + "</strong> on your account is " + daysLate
                    + " days overdue. Please pay today, or contact us now so we can agree a plan before further steps are taken.";
            case "FIRM" -> "<strong>" + e(owing) + "</strong> on your account is " + daysLate + " days overdue. Please pay it as soon as you can, or contact us if there is a problem.";
            default -> "Our records show <strong>" + e(owing) + "</strong> is overdue on your account. It may be a simple oversight. If you have already paid, thank you, and please ignore this email.";
        };
        StringBuilder items = new StringBuilder("<ul style=\"padding-left:18px;\">");
        for (String l : lines) items.append("<li>").append(e(l)).append("</li>");
        items.append("</ul>");
        String pay = bankLine == null || bankLine.isBlank() ? ""
                : "<p>Pay by EFT to " + e(bankLine) + (reference == null || reference.isBlank() ? "" : ". Use this reference: <strong>" + e(reference) + "</strong>") + ".</p>";
        return shell("<p>Dear <strong>" + e(lessee) + "</strong>,</p><p>" + open + "</p>" + items + pay
                + "<p>If you would like a copy of your statement, reply to this email.</p>", landlord, contact);
    }

    /** The email that carries a notice or statement PDF. */
    public static String cover(String lessee, String landlord, String contact, String what) {
        return shell("<p>Dear <strong>" + e(lessee) + "</strong>,</p><p>Please find your " + e(what) + " attached.</p>"
                + "<p>If anything looks wrong, reply to this email and we will look at it.</p>", landlord, contact);
    }

    /** Plain-text version of an HTML message, for the text part of the email. */
    public static String toText(String html) {
        if (html == null) return "";
        return html.replaceAll("(?i)<br\\s*/?>|</p>|</li>|</div>", "\n").replaceAll("<[^>]+>", "")
                .replace("&amp;", "&").replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
                .replaceAll("\n{3,}", "\n\n").trim();
    }

    public record DigestSection(String title, java.util.List<String> lines) {}

    public static String digest(String landlord, String weekOf, java.util.List<DigestSection> sections) {
        StringBuilder b = new StringBuilder("<p>Your property week, " + e(weekOf) + ".</p>");
        boolean any = false;
        for (DigestSection s : sections) {
            if (s.lines().isEmpty()) continue;
            any = true;
            b.append("<p style=\"margin-bottom:4px;\"><strong>").append(e(s.title())).append("</strong></p><ul style=\"margin-top:0;padding-left:18px;\">");
            for (String l : s.lines()) b.append("<li>").append(e(l)).append("</li>");
            b.append("</ul>");
        }
        if (!any) b.append("<p>Nothing needs your attention this week.</p>");
        return shell(b.toString(), landlord, null);
    }

    private static String e(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }
}
