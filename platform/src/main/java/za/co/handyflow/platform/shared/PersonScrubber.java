package za.co.handyflow.platform.shared;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Takes people out of a text before it leaves HandyFlow: the names and numbers it is told about, and whatever looks like an identity number, an email address, a phone number or a filled-in name field. */
public final class PersonScrubber {

    public static final String GONE = "[removed]";

    /** @param removed how many places were changed */
    public record Clean(String text, int removed) {}

    private static final Pattern EMAIL = Pattern.compile("[\\w.+-]+@[\\w-]+(\\.[\\w-]+)+"),
            PHONE = Pattern.compile("(?<![\\d.])(?:\\+27|0027|0)[ -]?\\d{2}[ -]?\\d{3}[ -]?\\d{4}(?![\\d.]\\d|\\d)"),
            THIRTEEN = Pattern.compile("(?<![\\d.])\\d{6}[ ]?\\d{4}[ ]?\\d{3}(?![\\d.]\\d|\\d)"),
            JSON_FIELD = Pattern.compile("(?i)(\"[\\w ]*(?:patient|surname|first ?name|last ?name|full ?name|id ?number|passport|date ?of ?birth|dob|phone|mobile|cell|email|address|member ?n(?:o|umber))[\\w ]*\"\\s*:\\s*)(\"(?:[^\"\\\\]|\\\\.)*\"|\\d+)"),
            LABEL = Pattern.compile("(?im)^(\\s*(?:patient(?: name)?|name|surname|id(?: number| no)?|date of birth|dob|address|tel|phone|cell|email|member (?:no|number))\\s*[:=]\\s*)(\\S.*)$");

    /** Words of a laboratory report that are also surnames. Alone they stay; next to the first name they go. */
    private static final Set<String> ALSO_WORDS = Set.of("white", "red", "black", "brown", "green", "gray", "grey", "iron", "low", "high", "blood", "normal", "may", "cell", "count", "large", "small", "young", "long", "short", "male", "female");

    private PersonScrubber() {}

    public static Clean clean(String text, Collection<String> people) {
        if (text == null || text.isEmpty()) return new Clean("", 0);
        int[] n = {0};
        String t = text;
        t = replace(JSON_FIELD, t, "$1\"" + GONE + "\"", n);
        t = replace(LABEL, t, "$1" + GONE, n);
        t = replace(EMAIL, t, GONE, n);
        for (String who : longestFirst(people)) t = replace(Pattern.compile("(?iu)(?<![\\p{L}\\p{N}])" + Pattern.quote(who).replace(" ", "\\E[\\s,._-]+\\Q") + "(?![\\p{L}\\p{N}])"), t, GONE, n);
        t = replace(THIRTEEN, t, GONE, n);   // also one with a wrong last digit: better too many than one too few
        t = replace(PHONE, t, GONE, n);
        return new Clean(t, n[0]);
    }

    /** The whole name in both orders, then each part of three letters or more. */
    private static List<String> longestFirst(Collection<String> people) {
        Set<String> all = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (String raw : people == null ? List.<String>of() : people) {
            String p = raw == null ? "" : raw.strip().replaceAll("[\\s,]+", " ");
            if (p.length() < 2) continue;
            all.add(p);
            String[] parts = p.split(" ");
            if (parts.length > 1) all.add(parts[parts.length - 1] + " " + String.join(" ", List.of(parts).subList(0, parts.length - 1)));
            for (String part : parts) if (part.length() >= 3 && !ALSO_WORDS.contains(part.toLowerCase(Locale.ROOT))) all.add(part);
        }
        List<String> out = new ArrayList<>(all);
        out.sort(Comparator.comparingInt(String::length).reversed());
        return out;
    }

    private static String replace(Pattern p, String text, String with, int[] n) {
        Matcher m = p.matcher(text);
        StringBuilder out = new StringBuilder();
        while (m.find()) { m.appendReplacement(out, with.startsWith("$1") ? with : Matcher.quoteReplacement(with)); n[0]++; }
        return m.appendTail(out).toString();
    }
}
