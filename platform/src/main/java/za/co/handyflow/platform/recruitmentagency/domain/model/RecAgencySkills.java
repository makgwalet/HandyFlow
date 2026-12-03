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

    // ── Same skill, different words ──────────────────────────────────────────

    /** Groups of names that mean the same thing, written as {@link #canonicalKey} keys. Kept short and unambiguous on purpose. */
    private static final String[][] SYNONYMS = {
            {"javascript", "js"}, {"typescript", "ts"}, {"nodejs", "node"}, {"react", "reactjs"}, {"vue", "vuejs"},
            {"postgres", "postgresql", "psql"}, {"sqlserver", "mssql"}, {"kubernetes", "k8s"},
            {"cplusplus", "cpp"}, {"artificialintelligence", "ai"}, {"machinelearning", "ml"}, {"humanresources", "hr"},
            {"powerbi", "pbi"}, {"office", "office365", "m365", "msoffice"}, {"excel", "msexcel"}, {"word", "msword"},
            {"powerpoint", "mspowerpoint"}, {"quickbooks", "qb", "qbo"},
            {"pastel", "sagepastel", "pastelpartner", "pastelevolution"}, {"sage", "sage50", "sagebusinesscloud"},
            {"customerservice", "customersupport", "clientservice"}, {"bookkeeping", "bookkeeper"},
            {"code14", "codeec", "licencecode14", "licensecode14"},
            {"pdp", "prodrivingpermit", "professionaldrivingpermit", "prdp"},
            {"forklift", "forkliftoperator", "forkliftlicence", "forkliftlicense"},
            {"welding", "welder"}, {"plumbing", "plumber"},
    };

    private static final Map<String, Integer> GROUP_OF = new java.util.HashMap<>();
    static {
        for (int g = 0; g < SYNONYMS.length; g++) for (String k : SYNONYMS[g]) GROUP_OF.putIfAbsent(k, g);
    }

    /** Lower case, symbols spelt out (c# becomes csharp), everything but letters and digits removed, a leading "ms" or "microsoft" dropped. */
    static String canonicalKey(String skill) {
        if (skill == null) return "";
        String t = skill.toLowerCase(Locale.ROOT).trim()
                .replace("c++", "cplusplus").replace("c#", "csharp").replace("f#", "fsharp").replace(".net", "dotnet");
        // "MS Excel" and "Microsoft Excel" are Excel, but "MSSQL" is not "SQL": only a separate word is dropped
        if (t.startsWith("microsoft ") || t.startsWith("ms ") || t.startsWith("ms-")) t = t.substring(t.indexOf(t.startsWith("microsoft ") ? ' ' : t.charAt(2)) + 1);
        return t.replaceAll("[^a-z0-9]", "");
    }

    // ── Whole-skill search keys ──────────────────────────────────────────────

    /** The key a skill is searched by: its canonical form, with synonyms folded to one name ("JS" and "JavaScript" give the same key). */
    public static String filterKey(String skill) {
        String k = canonicalKey(skill);
        if (k.isEmpty()) return "";
        Integer g = GROUP_OF.get(k);
        return g == null ? k : SYNONYMS[g][0];
    }

    /**
     * What is stored with a candidate so the pool can filter by whole skill: "|key|key|" holding each skill as a whole and each of its
     * words. So "Java 17" is found by "Java" and by "Java 17", but "JavaScript" is not found by "Java"; "JS" is found by "JavaScript".
     * Empty when there are no skills.
     */
    public static String indexKey(String skills) {
        java.util.LinkedHashSet<String> keys = new java.util.LinkedHashSet<>();
        for (String tag : parse(skills)) {
            String whole = filterKey(tag);
            if (!whole.isEmpty()) keys.add(whole);
            for (String word : tag.split("[\\s/&+-]+")) {
                String w = filterKey(word);
                // single letters and bare numbers are not worth searching by ("a", "17")
                if (w.length() >= 2 && !w.matches("\\d+")) keys.add(w);
            }
        }
        return keys.isEmpty() ? "" : "|" + String.join("|", keys) + "|";
    }

    /** True when two skill names mean the same: the same once tidied ("Power BI" and "PowerBI"), or listed together as synonyms. */
    public static boolean sameSkill(String a, String b) {
        String ka = canonicalKey(a), kb = canonicalKey(b);
        if (ka.isEmpty() || kb.isEmpty()) return false;
        if (ka.equals(kb)) return true;
        Integer ga = GROUP_OF.get(ka), gb = GROUP_OF.get(kb);
        return ga != null && ga.equals(gb);
    }
}
