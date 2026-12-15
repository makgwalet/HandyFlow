package za.co.handyflow.platform.bookingagency.domain.model;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * Finding the client a call or chat is for, from what the agent has: the number that was dialled, or a name. Pure.
 * A number (7 or more digits) is matched on its last 9 digits, so 082 555 1234, +27 82 555 1234 and 0825551234 are the same number.
 * The dialled (answering) number ranks above the client contact's own phone; a trading name that starts with the text ranks above one that only contains it.
 */
public final class ClientLookupRules {

    private ClientLookupRules() {}

    public static final int MIN_TEXT = 2;
    public static final int MIN_DIGITS = 7;

    public record Candidate(UUID id, String tradingName, String contactName, String contactPhone, String answeringNumber) {}

    public record Match(Candidate client, int score, String matchedOn) {}

    public static String tail(String s) {
        if (s == null) return "";
        StringBuilder d = new StringBuilder();
        for (char c : s.toCharArray()) if (c >= '0' && c <= '9') d.append(c);
        return d.length() > 9 ? d.substring(d.length() - 9) : d.toString();
    }

    /** True when the text is a phone number rather than a name. */
    public static boolean looksLikeNumber(String q) {
        if (q == null) return false;
        int digits = 0, others = 0;
        for (char c : q.toCharArray()) {
            if (c >= '0' && c <= '9') digits++;
            else if (!(c == ' ' || c == '+' || c == '-' || c == '(' || c == ')' || c == '.')) others++;
        }
        return others == 0 && digits >= MIN_DIGITS;
    }

    /** Up to {@code limit} matches, best first, ties by name. Text shorter than two characters finds nothing. */
    public static List<Match> rank(String query, List<Candidate> all, int limit) {
        String q = query == null ? "" : query.trim();
        if (q.length() < MIN_TEXT) return List.of();
        List<Match> out = new ArrayList<>();
        boolean number = looksLikeNumber(q);
        String qTail = tail(q);
        String ql = q.toLowerCase(Locale.ROOT);
        for (Candidate c : all) {
            int score = 0;
            String on = null;
            if (number) {
                if (!tail(c.answeringNumber()).isEmpty() && tail(c.answeringNumber()).equals(qTail)) { score = 100; on = "Number we answer for"; }
                else if (!tail(c.contactPhone()).isEmpty() && tail(c.contactPhone()).equals(qTail)) { score = 60; on = "Contact's phone"; }
            } else {
                String name = c.tradingName() == null ? "" : c.tradingName().toLowerCase(Locale.ROOT);
                String contact = c.contactName() == null ? "" : c.contactName().toLowerCase(Locale.ROOT);
                if (name.startsWith(ql)) { score = 50; on = "Name"; }
                else if (name.contains(ql)) { score = 40; on = "Name"; }
                else if (contact.contains(ql)) { score = 20; on = "Contact"; }
            }
            if (score > 0) out.add(new Match(c, score, on));
        }
        out.sort(Comparator.comparingInt(Match::score).reversed().thenComparing(m -> m.client().tradingName() == null ? "" : m.client().tradingName().toLowerCase(Locale.ROOT)));
        return out.size() > limit ? new ArrayList<>(out.subList(0, limit)) : out;
    }
}
