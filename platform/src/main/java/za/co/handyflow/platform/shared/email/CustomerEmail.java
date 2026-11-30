package za.co.handyflow.platform.shared.email;

import java.util.List;
import java.util.regex.Pattern;

/**
 * The layout of an email a tenant sends to its own customer: the tenant's name and colour on top, the message, optional facts and
 * button, the tenant's signature, and a small "sent with HandyFlow" line. Table layout with inline styles only, because mail clients
 * ignore most of CSS. Every piece of text is escaped here; callers pass plain text.
 */
public final class CustomerEmail {

    private CustomerEmail() {}

    /** Who is sending. {@code accent} must be a validated hex colour; {@code logoCid} is the Content-ID of an inline image, or null. */
    public record Brand(String companyName, String accent, String logoCid, String signatureHtml, String replyTo, String contactLine) {
        public Brand {
            companyName = companyName == null || companyName.isBlank() ? "Your supplier" : companyName.trim();
            accent = accent != null && HEX.matcher(accent).matches() ? accent : "#1B3A6B";
            signatureHtml = signatureHtml == null ? "" : signatureHtml;
            contactLine = contactLine == null ? "" : contactLine.trim();
        }
    }

    public record Fact(String label, String value) {}

    public enum Tone { INFO, WARN, URGENT, OK }

    public record Callout(Tone tone, String text) {}

    public record Button(String label, String url) {}

    /** The message itself. Plain text everywhere. */
    public record Content(String preheader, String heading, String greeting, List<String> paragraphs, List<Fact> facts,
                          Callout callout, Button button, String footnote) {
        public Content {
            paragraphs = paragraphs == null ? List.of() : List.copyOf(paragraphs);
            facts = facts == null ? List.of() : List.copyOf(facts);
        }
    }

    private static final Pattern HEX = Pattern.compile("^#[0-9A-Fa-f]{6}$");

    private static String e(String s) {
        if (s == null) return "";
        return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&#39;");
    }

    /** Only web links are allowed in a button; anything else renders as no button at all. */
    static boolean safeUrl(String url) {
        if (url == null) return false;
        String u = url.trim().toLowerCase();
        return (u.startsWith("https://") || u.startsWith("http://")) && !u.contains("\"") && !u.contains(" ") && !u.contains("<");
    }

    private static String toneBg(Tone t) {
        return switch (t == null ? Tone.INFO : t) { case INFO -> "#F0F9FF"; case WARN -> "#FFFBEB"; case URGENT -> "#FEF2F2"; case OK -> "#F0FDF4"; };
    }

    private static String toneEdge(Tone t) {
        return switch (t == null ? Tone.INFO : t) { case INFO -> "#0284C7"; case WARN -> "#D97706"; case URGENT -> "#DC2626"; case OK -> "#16A34A"; };
    }

    public static String html(Brand b, Content c) {
        StringBuilder h = new StringBuilder(4096);
        h.append("<!DOCTYPE html><html lang=\"en\"><head><meta charset=\"UTF-8\"><meta name=\"viewport\" content=\"width=device-width,initial-scale=1\">")
         .append("<title>").append(e(c.heading())).append("</title></head>")
         .append("<body style=\"margin:0;padding:0;background:#F1F5F9;font-family:Arial,Helvetica,sans-serif;\">");
        if (c.preheader() != null && !c.preheader().isBlank()) {
            h.append("<div style=\"display:none;max-height:0;overflow:hidden;opacity:0;color:transparent;\">").append(e(c.preheader())).append("</div>");
        }
        h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"background:#F1F5F9;\"><tr><td align=\"center\" style=\"padding:24px 12px;\">")
         .append("<table role=\"presentation\" width=\"560\" cellpadding=\"0\" cellspacing=\"0\" style=\"width:100%;max-width:560px;background:#FFFFFF;border-radius:8px;overflow:hidden;\">");

        // Header: the tenant, not HandyFlow.
        h.append("<tr><td style=\"background:").append(b.accent()).append(";padding:22px 28px;\">");
        if (b.logoCid() != null) {
            h.append("<img src=\"cid:").append(e(b.logoCid())).append("\" alt=\"").append(e(b.companyName()))
             .append("\" height=\"40\" style=\"display:block;height:40px;max-width:200px;border:0;\">");
        } else {
            h.append("<span style=\"color:#FFFFFF;font-size:20px;font-weight:bold;\">").append(e(b.companyName())).append("</span>");
        }
        h.append("</td></tr>");

        h.append("<tr><td style=\"padding:28px;\">");
        h.append("<h1 style=\"margin:0 0 16px;font-size:20px;line-height:1.3;color:#0F172A;\">").append(e(c.heading())).append("</h1>");
        if (c.greeting() != null && !c.greeting().isBlank()) h.append(p(c.greeting()));
        for (String para : c.paragraphs()) h.append(p(para));

        if (!c.facts().isEmpty()) {
            h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:8px 0 20px;border:1px solid #E2E8F0;border-radius:6px;\">");
            for (Fact f : c.facts()) {
                h.append("<tr><td style=\"padding:9px 14px;font-size:13px;color:#64748B;border-bottom:1px solid #F1F5F9;\">").append(e(f.label()))
                 .append("</td><td align=\"right\" style=\"padding:9px 14px;font-size:14px;font-weight:bold;color:#0F172A;border-bottom:1px solid #F1F5F9;\">")
                 .append(e(f.value())).append("</td></tr>");
            }
            h.append("</table>");
        }
        if (c.callout() != null && c.callout().text() != null && !c.callout().text().isBlank()) {
            h.append("<table role=\"presentation\" width=\"100%\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:8px 0 20px;\"><tr><td style=\"background:")
             .append(toneBg(c.callout().tone())).append(";border-left:4px solid ").append(toneEdge(c.callout().tone()))
             .append(";padding:12px 14px;font-size:14px;line-height:1.5;color:#1E293B;\">").append(e(c.callout().text())).append("</td></tr></table>");
        }
        if (c.button() != null && safeUrl(c.button().url())) {
            h.append("<table role=\"presentation\" cellpadding=\"0\" cellspacing=\"0\" style=\"margin:8px 0 20px;\"><tr><td style=\"background:")
             .append(b.accent()).append(";border-radius:6px;\"><a href=\"").append(e(c.button().url().trim()))
             .append("\" style=\"display:inline-block;padding:12px 24px;color:#FFFFFF;font-size:14px;font-weight:bold;text-decoration:none;\">")
             .append(e(c.button().label())).append("</a></td></tr></table>");
        }
        if (c.footnote() != null && !c.footnote().isBlank()) {
            h.append("<p style=\"margin:0 0 16px;font-size:12px;line-height:1.5;color:#64748B;\">").append(e(c.footnote())).append("</p>");
        }
        h.append(b.signatureHtml().isBlank() ? defaultSignature(b) : b.signatureHtml());
        h.append("</td></tr>");

        h.append("<tr><td style=\"background:#F8FAFC;border-top:1px solid #E2E8F0;padding:14px 28px;font-size:11px;line-height:1.6;color:#94A3B8;\">");
        if (!b.contactLine().isBlank()) h.append(e(b.contactLine())).append("<br>");
        h.append("Sent on behalf of ").append(e(b.companyName())).append(" with HandyFlow.</td></tr>");
        h.append("</table></td></tr></table></body></html>");
        return h.toString();
    }

    private static String p(String s) {
        return "<p style=\"margin:0 0 16px;font-size:14px;line-height:1.6;color:#374151;\">" + e(s) + "</p>";
    }

    private static String defaultSignature(Brand b) {
        return "<p style=\"margin:20px 0 0;font-size:14px;line-height:1.6;color:#374151;\">Kind regards,<br><strong>" + e(b.companyName()) + "</strong></p>";
    }

    /** The same message as plain text, for mail clients and spam filters that want one. */
    public static String text(Brand b, Content c) {
        StringBuilder t = new StringBuilder();
        t.append(c.heading()).append("\n\n");
        if (c.greeting() != null && !c.greeting().isBlank()) t.append(c.greeting()).append("\n\n");
        for (String para : c.paragraphs()) t.append(para).append("\n\n");
        for (Fact f : c.facts()) t.append(f.label()).append(": ").append(f.value()).append("\n");
        if (!c.facts().isEmpty()) t.append("\n");
        if (c.callout() != null && c.callout().text() != null && !c.callout().text().isBlank()) t.append(c.callout().text()).append("\n\n");
        if (c.button() != null && safeUrl(c.button().url())) t.append(c.button().label()).append(": ").append(c.button().url().trim()).append("\n\n");
        if (c.footnote() != null && !c.footnote().isBlank()) t.append(c.footnote()).append("\n\n");
        t.append("Kind regards,\n").append(b.companyName()).append("\n");
        if (!b.contactLine().isBlank()) t.append(b.contactLine()).append("\n");
        t.append("\nSent on behalf of ").append(b.companyName()).append(" with HandyFlow.\n");
        return t.toString();
    }
}
