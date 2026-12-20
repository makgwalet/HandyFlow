package za.co.handyflow.platform.pos.application.internal;

import java.util.regex.Pattern;

/** POS-5: pure rules for POS emails: one clean address, a short message, the subject, file name and body wording. */
final class PosMailRules {
    private PosMailRules() {}

    private static final Pattern ADDRESS = Pattern.compile("^[^@\\s,;<>\"]+@[^@\\s,;<>\"]+\\.[^@\\s,;<>\"]+$");

    /** One address only: a list, a name in angle brackets or a line break could send mail somewhere unintended. */
    static String addressProblem(String to) {
        if (to == null || to.isBlank()) return "Enter the email address to send it to";
        String a = to.trim();
        if (a.length() > 254 || !ADDRESS.matcher(a).matches()) return "Enter one valid email address";
        return null;
    }

    static String messageProblem(String message) {
        return message != null && message.length() > 1000 ? "The message is too long (1000 letters at most)" : null;
    }

    static String esc(String s) {
        return s == null ? "" : s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;");
    }

    private static String clean(String s) { return s == null ? "" : s.replaceAll("[\\r\\n]+", " ").trim(); }

    /** "Company: Tax invoice POS-0001". */
    static String subject(String company, String documentTitle, String number) {
        String co = clean(company);
        return (co.isEmpty() ? "" : co + ": ") + clean(documentTitle) + (clean(number).isEmpty() ? "" : " " + clean(number));
    }

    static String fileName(String documentTitle, String number) {
        String base = clean(documentTitle).toLowerCase(java.util.Locale.ROOT).replaceAll("[^a-z0-9]+", "-").replaceAll("^-|-$", "");
        String ref = clean(number).replaceAll("[^A-Za-z0-9._-]", "-").replaceAll("-{2,}", "-").replaceAll("^-|-$", "");
        if (ref.length() > 60) ref = ref.substring(0, 60);
        if (base.isEmpty()) base = "document";
        return ref.isEmpty() ? base + ".pdf" : base + "-" + ref + ".pdf";
    }

    /** The email body; everything a person typed is escaped. */
    static String body(String company, String documentTitle, String number, String message) {
        StringBuilder b = new StringBuilder("<p>Please find your " + esc(clean(documentTitle).toLowerCase(java.util.Locale.ROOT))
                + (clean(number).isEmpty() ? "" : " " + esc(clean(number))) + " attached as a PDF.</p>");
        if (message != null && !message.isBlank()) b.append("<p>").append(esc(message.trim()).replace("\n", "<br>")).append("</p>");
        b.append("<p>").append(esc(clean(company))).append("</p>");
        return b.toString();
    }
}
