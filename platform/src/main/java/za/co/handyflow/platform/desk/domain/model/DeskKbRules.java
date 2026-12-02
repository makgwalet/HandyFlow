package za.co.handyflow.platform.desk.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Knowledge-base rules: what an article must contain, how a search phrase is turned into words, and how an article
 * is scored against them. Pure, no I/O. Search is plain word matching (title counts most, then summary, then body);
 * it needs no database extension and is fine for the hundreds of articles a company writes.
 */
public final class DeskKbRules {

    public static final int MAX_TITLE = 200, MAX_SUMMARY = 500, MAX_BODY = 20_000, MAX_TERMS = 8, MIN_TERM = 3;
    public static final Set<String> STATUSES = Set.of("DRAFT", "PUBLISHED", "ARCHIVED");
    public static final Set<String> AUDIENCES = Set.of("INTERNAL", "PUBLIC");

    private static final Set<String> STOP = Set.of("the", "and", "for", "with", "that", "this", "from", "have", "has", "not", "are",
            "was", "were", "can", "cant", "how", "why", "what", "when", "where", "does", "did", "you", "your", "our", "its", "but",
            "all", "any", "get", "got", "into", "out", "off", "will", "would", "could", "should", "need", "please", "help");

    private DeskKbRules() {}

    /** Message when the article cannot be saved, otherwise null. */
    public static String problem(String title, String summary, String body, String audience) {
        if (title == null || title.isBlank()) return "Give the article a title.";
        if (title.strip().length() > MAX_TITLE) return "The title is too long (maximum " + MAX_TITLE + " characters).";
        if (summary != null && summary.strip().length() > MAX_SUMMARY) return "The summary is too long (maximum " + MAX_SUMMARY + " characters).";
        if (body == null || body.isBlank()) return "Write the article text.";
        if (body.length() > MAX_BODY) return "The article is too long (maximum " + MAX_BODY + " characters).";
        if (audience == null || !AUDIENCES.contains(audience)) return "Audience must be INTERNAL or PUBLIC.";
        return null;
    }

    /** Whether the article may move from one status to another (draft -> published -> archived, and back to draft). */
    public static boolean canMove(String from, String to) {
        if (from == null || to == null || from.equals(to)) return false;
        return switch (from) {
            case "DRAFT" -> "PUBLISHED".equals(to);
            case "PUBLISHED" -> "ARCHIVED".equals(to) || "DRAFT".equals(to);
            case "ARCHIVED" -> "DRAFT".equals(to);
            default -> false;
        };
    }

    /** Search words from a phrase: lower case, letters and digits, at least 3 characters, no filler words, no repeats, at most 8. */
    public static List<String> terms(String phrase) {
        List<String> out = new ArrayList<>();
        if (phrase == null) return out;
        for (String t : phrase.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+")) {
            if (t.length() < MIN_TERM || STOP.contains(t) || out.contains(t)) continue;
            out.add(t);
            if (out.size() >= MAX_TERMS) break;
        }
        return out;
    }

    /** Points for an article against the words; 0 means no match. Title hit 5, summary 3, body 1 (per word). */
    public static int score(List<String> terms, String title, String summary, String body) {
        if (terms == null || terms.isEmpty()) return 0;
        String t = lower(title), s = lower(summary), b = lower(body);
        int total = 0;
        for (String term : terms) {
            if (t.contains(term)) total += 5;
            if (s.contains(term)) total += 3;
            if (b.contains(term)) total += 1;
        }
        return total;
    }

    /** A short plain-text preview for lists: the summary, or the start of the body cut at a word. */
    public static String snippet(String summary, String body, int max) {
        String base = summary != null && !summary.isBlank() ? summary : (body == null ? "" : body);
        String flat = base.replaceAll("\\s+", " ").strip();
        if (flat.length() <= max) return flat;
        int cut = flat.lastIndexOf(' ', max);
        return flat.substring(0, cut > max / 2 ? cut : max).strip() + "...";
    }

    private static String lower(String v) { return v == null ? "" : v.toLowerCase(Locale.ROOT); }
}
