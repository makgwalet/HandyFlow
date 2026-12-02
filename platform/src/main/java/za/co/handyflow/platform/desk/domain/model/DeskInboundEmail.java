package za.co.handyflow.platform.desk.domain.model;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Rules for turning an email into a customer reply. Outgoing customer emails carry a reply address such as
 * {@code desk+<ticket token>@mail.example.com}; the token in it says which ticket a reply belongs to.
 */
public final class DeskInboundEmail {

    private DeskInboundEmail() {}

    public static final int MAX_BODY = 10_000;
    private static final Pattern TOKEN = Pattern.compile("[A-Za-z0-9_-]{16,100}");

    /** The address replies should go to, or null when inbound email is not set up. */
    public static String replyAddress(String prefix, String token, String domain) {
        if (blank(domain) || blank(token) || blank(prefix)) return null;
        return prefix.strip() + "+" + token.strip() + "@" + domain.strip().toLowerCase(Locale.ROOT);
    }

    /** The ticket token in an address like {@code desk+TOKEN@domain} (a display name or angle brackets are allowed), or null. */
    public static String tokenFromRecipient(String recipients, String prefix, String domain) {
        if (blank(recipients) || blank(prefix) || blank(domain)) return null;
        String want = domain.strip().toLowerCase(Locale.ROOT);
        for (String part : recipients.split("[,;]")) {
            String a = part.strip();
            int lt = a.lastIndexOf('<'), gt = a.lastIndexOf('>');
            if (lt >= 0 && gt > lt) a = a.substring(lt + 1, gt).strip();
            int at = a.lastIndexOf('@');
            if (at <= 0 || !a.substring(at + 1).toLowerCase(Locale.ROOT).equals(want)) continue;
            String local = a.substring(0, at);
            int plus = local.indexOf('+');
            if (plus <= 0 || !local.substring(0, plus).equalsIgnoreCase(prefix.strip())) continue;
            String token = local.substring(plus + 1);
            if (TOKEN.matcher(token).matches()) return token;
        }
        return null;
    }

    /** True for automatic replies (out of office, delivery notices, bulk mail) that must never reopen a ticket. */
    public static boolean isAutomatic(String subject, String autoSubmitted, String precedence) {
        if (!blank(autoSubmitted) && !autoSubmitted.strip().equalsIgnoreCase("no")) return true;
        if (!blank(precedence)) {
            String p = precedence.strip().toLowerCase(Locale.ROOT);
            if (p.equals("bulk") || p.equals("junk") || p.equals("list")) return true;
        }
        if (!blank(subject)) {
            String s = subject.strip().toLowerCase(Locale.ROOT);
            return s.startsWith("automatic reply") || s.startsWith("auto:") || s.startsWith("auto-reply") || s.startsWith("autoreply")
                    || s.startsWith("out of office") || s.startsWith("undeliverable") || s.startsWith("delivery status notification")
                    || s.startsWith("mail delivery failed");
        }
        return false;
    }

    private static final Pattern WROTE = Pattern.compile("^(on .{5,200} wrote:|.{0,80}<[^>]+@[^>]+> wrote:)\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern ORIGINAL = Pattern.compile("^-{2,}\\s*(original message|forwarded message)\\s*-{2,}\\s*$", Pattern.CASE_INSENSITIVE);
    private static final Pattern HEADER_BLOCK = Pattern.compile("^(from|sent|date|to|subject):\\s.*$", Pattern.CASE_INSENSITIVE);

    /** The new text of a reply: what follows is a quote of earlier messages or a signature, and is dropped. */
    public static String newText(String raw) {
        if (raw == null) return "";
        String[] lines = raw.replace("\r\n", "\n").replace('\r', '\n').split("\n", -1);
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i];
            String t = line.strip();
            if (WROTE.matcher(t).matches() || ORIGINAL.matcher(t).matches() || t.equals("--") || t.equals("-- ")) break;
            // "From: ...  Sent: ..." header blocks that mail programs put above a quoted message
            if (HEADER_BLOCK.matcher(t).matches() && i + 1 < lines.length && HEADER_BLOCK.matcher(lines[i + 1].strip()).matches()) break;
            if (t.startsWith(">")) continue;
            out.append(line).append('\n');
        }
        String text = out.toString().strip();
        return text.length() > MAX_BODY ? text.substring(0, MAX_BODY) : text;
    }

    /** The name to show on the reply: the sender's display name, otherwise the part of the address before the @. */
    public static String authorName(String fromName, String fromEmail) {
        if (!blank(fromName)) return cut(fromName.strip().replaceAll("[\\r\\n\\t]+", " "), 200);
        if (blank(fromEmail)) return "Customer";
        String e = fromEmail.strip();
        int at = e.indexOf('@');
        return cut(at > 0 ? e.substring(0, at) : e, 200);
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
    private static String cut(String s, int max) { return s.length() > max ? s.substring(0, max) : s; }
}
