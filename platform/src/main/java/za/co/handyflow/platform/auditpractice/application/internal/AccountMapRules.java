package za.co.handyflow.platform.auditpractice.application.internal;

import java.util.ArrayList;
import java.util.List;

/** Rules for the account map of an engagement, and reading pasted account lists. Pure, so tested without Spring or a database. */
public final class AccountMapRules {

    private AccountMapRules() {}

    public static final int MAX_LINES = 2000;

    public record Line(String code, String name, String caption) {}
    public record Parsed(List<Line> lines, List<String> problems) {}

    public static String rowProblem(String code, String name, String caption, Boolean inScope, String reason) {
        if (code == null || code.isBlank()) return "Enter the account code";
        if (code.trim().length() > 40) return "The account code is too long (40 characters at most)";
        if (name == null || name.isBlank()) return "Enter the account name";
        if (name.trim().length() > 200) return "The account name is too long (200 characters at most)";
        if (caption == null || caption.isBlank()) return "Enter the financial statement line this account belongs to";
        if (caption.trim().length() > 200) return "The statement line is too long (200 characters at most)";
        if (Boolean.FALSE.equals(inScope) && (reason == null || reason.isBlank())) return "Record why this account is out of scope";
        return null;
    }

    /**
     * Reads pasted lines of "code, name, statement line". Tabs are used if the line has one, otherwise commas
     * (any further commas belong to the statement line). A first line that looks like a header is skipped. Bad lines are reported, not guessed at.
     */
    public static Parsed parse(String text) {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) { problems.add("Paste at least one line"); return new Parsed(lines, problems); }
        String[] raw = text.split("\\R");
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            String l = raw[i];
            if (l.isBlank()) continue;
            if (++n > MAX_LINES) { problems.add("Too many lines (" + MAX_LINES + " at most)"); break; }
            String[] p = l.indexOf('\t') >= 0 ? l.split("\t", 3) : l.split(",", 3);
            if (n == 1 && p.length >= 1 && isHeader(p[0])) continue;
            if (p.length < 3) { problems.add("Line " + (i + 1) + ": expected code, name and statement line"); continue; }
            String why = rowProblem(p[0], p[1], p[2], true, null);
            if (why != null) { problems.add("Line " + (i + 1) + ": " + why); continue; }
            lines.add(new Line(p[0].trim(), p[1].trim(), p[2].trim()));
        }
        return new Parsed(lines, problems);
    }

    private static boolean isHeader(String first) {
        String f = first.trim().toLowerCase();
        return f.equals("code") || f.equals("account code") || f.equals("account");
    }
}
