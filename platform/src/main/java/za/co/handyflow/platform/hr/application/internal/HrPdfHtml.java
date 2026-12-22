package za.co.handyflow.platform.hr.application.internal;

import java.util.Base64;

/**
 * Small helpers for the HR documents that are assembled as HTML in code and printed by the shared renderer. Every value that came from a person
 * or a database goes through {@link #esc} first, so a name or a note can never add markup. Images are embedded as data URIs and never fetched.
 */
final class HrPdfHtml {

    private HrPdfHtml() {}

    /** Escapes text for HTML. Null becomes an empty string. */
    static String esc(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder(s.length() + 16);
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            switch (c) {
                case '&' -> b.append("&amp;");
                case '<' -> b.append("&lt;");
                case '>' -> b.append("&gt;");
                case '"' -> b.append("&quot;");
                case '\'' -> b.append("&#39;");
                default -> b.append(c);
            }
        }
        return b.toString();
    }

    /** Escapes text and keeps line breaks. */
    static String escLines(String s) { return esc(s).replace("\r\n", "\n").replace("\n", "<br/>"); }

    /**
     * A data URI for a logo, only when the bytes really are a PNG, JPEG or GIF. Anything else gives null and the document goes ahead without a
     * logo.
     */
    static String logoDataUri(byte[] bytes) {
        if (bytes == null || bytes.length < 4 || bytes.length > 2_000_000) return null;
        String mime;
        if ((bytes[0] & 0xFF) == 0x89 && bytes[1] == 'P' && bytes[2] == 'N' && bytes[3] == 'G') mime = "image/png";
        else if ((bytes[0] & 0xFF) == 0xFF && (bytes[1] & 0xFF) == 0xD8) mime = "image/jpeg";
        else if (bytes[0] == 'G' && bytes[1] == 'I' && bytes[2] == 'F') mime = "image/gif";
        else return null;
        return "data:" + mime + ";base64," + Base64.getEncoder().encodeToString(bytes);
    }

    /** A complete page: the given style block, a footer text on every page with its page number, and the body. */
    static String page(String footer, String css, String body) {
        return "<!DOCTYPE html><html><head><meta charset=\"UTF-8\"/><style>"
                + "@page { size: A4; margin: 14mm 14mm 18mm 14mm; @bottom-left { content: \"" + cssString(footer) + "\"; font-size: 8pt; color: #64748B; } "
                + "@bottom-right { content: \"Page \" counter(page) \" of \" counter(pages); font-size: 8pt; color: #64748B; } }"
                + "* { box-sizing: border-box; } body { font-family: 'Liberation Sans', sans-serif; font-size: 10pt; color: #0F172A; margin: 0; }"
                + "table { border-collapse: collapse; width: 100%; } td, th { vertical-align: top; text-align: left; padding: 0; }"
                + ".r { text-align: right; } .muted { color: #64748B; }"
                + css + "</style></head><body>" + body + "</body></html>";
    }

    /** Makes text safe inside a CSS string. */
    static String cssString(String s) {
        if (s == null) return "";
        StringBuilder b = new StringBuilder();
        for (char c : s.toCharArray()) {
            if (c == '"' || c == '\\') b.append('\\').append(c);
            else if (c == '<') b.append("\\3C ");
            else if (c == '>') b.append("\\3E ");
            else if (c == '\n' || c == '\r') b.append(' ');
            else if (c < 0x20) { /* dropped */ }
            else b.append(c);
        }
        return b.toString();
    }

    /** The first six digits of an ID number and then stars. Short values are returned as they are. */
    static String maskId(String id) {
        if (id == null || id.length() < 6) return id;
        return id.substring(0, 6) + "*****";
    }

    /** Only the last four digits of a bank account. */
    static String maskBankAccount(String acc) {
        if (acc == null || acc.length() < 4) return "****";
        return "****" + acc.substring(acc.length() - 4);
    }
}
