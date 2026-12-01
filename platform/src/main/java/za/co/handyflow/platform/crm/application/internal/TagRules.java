package za.co.handyflow.platform.crm.application.internal;

import java.util.regex.Pattern;

/** What a customer tag may look like. Pure, no database. Tags are free text per account, so this is the only gate. */
public final class TagRules {
    public static final int MAX_LENGTH = 50;
    private static final Pattern ALLOWED = Pattern.compile("[\\p{L}\\p{N} _&+#-]+");

    private TagRules() {}

    /** Trimmed, lower case, inner spaces collapsed. Throws a plain message when the tag is empty, too long or has odd characters. */
    public static String clean(String tag) {
        if (tag == null || tag.isBlank()) throw new IllegalArgumentException("A tag cannot be empty.");
        String t = tag.strip().toLowerCase().replaceAll("\\s+", " ");
        if (t.length() > MAX_LENGTH) throw new IllegalArgumentException("A tag can be at most " + MAX_LENGTH + " characters.");
        if (!ALLOWED.matcher(t).matches()) throw new IllegalArgumentException("A tag can use letters, numbers, spaces and - _ & + # only.");
        return t;
    }

    public static boolean isValid(String tag) {
        try { clean(tag); return true; } catch (IllegalArgumentException e) { return false; }
    }
}
