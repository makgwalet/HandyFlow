package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** What a structured interview result looks like: an overall rating, a recommendation, and a score for each thing looked at. Pure rules, no database. */
public final class RecAgencyInterviewResultRules {
    private RecAgencyInterviewResultRules() {}

    public static final Set<String> RECOMMENDATIONS = Set.of("STRONG_YES", "YES", "MAYBE", "NO");
    public static final int MAX_CRITERIA = 12;
    public static final int MAX_NAME = 60;

    public record Criterion(String name, int score) {}

    /** The values after checking, ready to store. */
    public record Clean(int rating, String recommendation, List<Criterion> criteria) {}

    public static Clean check(Integer rating, String recommendation, List<Criterion> criteria) {
        if (rating == null || rating < 1 || rating > 5) throw new IllegalArgumentException("Rate the candidate from 1 to 5");
        String rec = recommendation == null || recommendation.isBlank() ? null : recommendation.trim().toUpperCase(Locale.ROOT);
        if (rec == null || !RECOMMENDATIONS.contains(rec)) throw new IllegalArgumentException("Say whether you would put them forward: strong yes, yes, maybe or no");
        List<Criterion> out = new ArrayList<>();
        Set<String> seen = new java.util.HashSet<>();
        if (criteria != null) {
            for (Criterion c : criteria) {
                if (c == null) continue;
                String name = c.name() == null ? "" : c.name().replaceAll("[\\p{Cntrl}|]", " ").trim().replaceAll("\\s{2,}", " ");
                if (name.isEmpty()) throw new IllegalArgumentException("Every score needs a name");
                if (name.length() > MAX_NAME) throw new IllegalArgumentException("A score's name is too long (" + MAX_NAME + " characters at most)");
                if (c.score() < 1 || c.score() > 5) throw new IllegalArgumentException("Score \"" + name + "\" from 1 to 5");
                if (!seen.add(name.toLowerCase(Locale.ROOT))) throw new IllegalArgumentException("\"" + name + "\" is scored twice");
                out.add(new Criterion(name, c.score()));
            }
        }
        if (out.size() > MAX_CRITERIA) throw new IllegalArgumentException("Score at most " + MAX_CRITERIA + " things");
        return new Clean(rating, rec, List.copyOf(out));
    }

    /** One line per score, "score|name"; names cannot hold a bar or a line break (they were removed by {@link #check}). */
    public static String encode(List<Criterion> criteria) {
        if (criteria == null || criteria.isEmpty()) return null;
        StringBuilder sb = new StringBuilder();
        for (Criterion c : criteria) {
            if (sb.length() > 0) sb.append('\n');
            sb.append(c.score()).append('|').append(c.name());
        }
        return sb.toString();
    }

    public static List<Criterion> decode(String text) {
        List<Criterion> out = new ArrayList<>();
        if (text == null || text.isBlank()) return out;
        for (String line : text.split("\n")) {
            int bar = line.indexOf('|');
            if (bar != 1) continue;
            char d = line.charAt(0);
            if (d < '1' || d > '5') continue;
            out.add(new Criterion(line.substring(bar + 1), d - '0'));
        }
        return out;
    }

    /** The average of the scores to one decimal place, or null when there are none. */
    public static BigDecimal average(List<Criterion> criteria) {
        if (criteria == null || criteria.isEmpty()) return null;
        int sum = 0;
        for (Criterion c : criteria) sum += c.score();
        return new BigDecimal(sum).divide(new BigDecimal(criteria.size()), 1, RoundingMode.HALF_UP);
    }
}
