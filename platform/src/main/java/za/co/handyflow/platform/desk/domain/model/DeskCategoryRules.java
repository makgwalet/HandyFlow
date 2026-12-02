package za.co.handyflow.platform.desk.domain.model;

import java.util.regex.Pattern;

/** What a ticket category may be called and look like. */
public final class DeskCategoryRules {

    private DeskCategoryRules() {}

    public static final int MAX_NAME = 100, MAX_DESCRIPTION = 500, MAX_SORT = 9999;
    private static final Pattern HEX = Pattern.compile("^#[0-9a-fA-F]{6}$");

    /** The first thing wrong with the input, or null when it is fine. */
    public static String problem(String name, String description, String color, int sortOrder) {
        if (name == null || name.isBlank()) return "A category needs a name.";
        if (name.strip().length() > MAX_NAME) return "A category name can be at most " + MAX_NAME + " characters.";
        if (description != null && description.strip().length() > MAX_DESCRIPTION) return "The description can be at most " + MAX_DESCRIPTION + " characters.";
        if (color != null && !color.isBlank() && !HEX.matcher(color.strip()).matches()) return "The colour must look like #1A2B3C.";
        if (sortOrder < 0 || sortOrder > MAX_SORT) return "The order must be between 0 and " + MAX_SORT + ".";
        return null;
    }

    public static String blankToNull(String v) {
        return v == null || v.isBlank() ? null : v.strip();
    }
}
