package za.co.handyflow.platform.recruitmentagency.domain.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Skills are kept as a comma-separated list, but always tidied the same way: trimmed, no blanks,
 * no repeats (ignoring capitals), a sensible length. That keeps filtering and matching predictable
 * without a separate skills table.
 */
public final class RecAgencySkills {

    public static final int MAX_TAGS = 40;
    public static final int MAX_TAG_LENGTH = 40;

    private RecAgencySkills() {}

    /** Splits on commas, semicolons and new lines. The first spelling of a skill wins. */
    public static List<String> parse(String text) {
        if (text == null || text.isBlank()) return List.of();
        Map<String, String> seen = new LinkedHashMap<>();
        for (String part : text.split("[,;\\n]")) {
            String tag = part.trim().replaceAll("\\s+", " ");
            if (tag.isEmpty()) continue;
            if (tag.length() > MAX_TAG_LENGTH) tag = tag.substring(0, MAX_TAG_LENGTH).trim();
            seen.putIfAbsent(tag.toLowerCase(Locale.ROOT), tag);
            if (seen.size() >= MAX_TAGS) break;
        }
        return new ArrayList<>(seen.values());
    }

    /** The tidy stored form, or null when there is nothing. */
    public static String normalise(String text) {
        List<String> tags = parse(text);
        return tags.isEmpty() ? null : String.join(", ", tags);
    }

    /** Lower-case keys, for comparing two lists of skills. */
    public static List<String> keys(String text) {
        return parse(text).stream().map(s -> s.toLowerCase(Locale.ROOT)).toList();
    }
}
