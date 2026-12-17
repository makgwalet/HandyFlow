package za.co.handyflow.platform.tasks.domain.rules;

/**
 * CSV cells for the Tasks exports. Quotes, commas and line breaks are escaped (RFC 4180). Free text that a spreadsheet would run
 * as a formula ("=cmd...", "+1", "-1", "@SUM") gets a leading apostrophe, so a hostile task title, name or time-log note cannot
 * execute when a manager opens the timesheet. Numbers and dates go through {@link #plain}, which does not guard, so they stay numbers.
 */
public final class TasksCsv {

    private TasksCsv() {}

    /** Free text: formula-guarded, then quoted when needed. Null is an empty cell. */
    public static String text(String value) {
        if (value == null || value.isEmpty()) return "";
        return quote(guard(value));
    }

    /** A value the system wrote itself (a date or a number): quoted when needed, never guarded. */
    public static String plain(String value) {
        return value == null ? "" : quote(value);
    }

    private static String guard(String v) {
        // Leading blanks are skipped, because some spreadsheets still read " =1+1" as a formula.
        int i = 0;
        while (i < v.length() && v.charAt(i) == ' ') i++;
        if (i == v.length()) return v;
        char first = v.charAt(i);
        boolean risky = first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r' || first == '\n';
        return risky ? "'" + v : v;
    }

    private static String quote(String v) {
        boolean needs = v.indexOf(',') >= 0 || v.indexOf('"') >= 0 || v.indexOf('\n') >= 0 || v.indexOf('\r') >= 0;
        return needs ? "\"" + v.replace("\"", "\"\"") + "\"" : v;
    }
}
