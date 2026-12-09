package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Rules for judgmental samples. Pure, so tested without Spring or a database. No statistical claim is made: the figures are what was selected and tested. */
public final class SampleRules {

    private SampleRules() {}

    public static final int MAX_ITEMS = 2000;

    public record Line(String ref, String description, BigDecimal amount) {}
    public record Parsed(List<Line> lines, List<String> problems) {}

    public static String sampleProblem(String title, String populationDesc, Integer count, BigDecimal value, String basis) {
        if (title == null || title.isBlank()) return "Give the sample a title";
        if (title.trim().length() > 300) return "The title is too long (300 characters at most)";
        if (populationDesc == null || populationDesc.isBlank()) return "Describe the population the sample is drawn from";
        if (count != null && count < 0) return "The population count cannot be negative";
        if (value != null && value.signum() < 0) return "The population value cannot be negative";
        if (basis == null || basis.isBlank()) return "Record why these items were selected";
        return null;
    }

    public static String openProblem(String sampleStatus) {
        return "OPEN".equals(sampleStatus) ? null : "A completed sample cannot be changed";
    }

    /** Reads pasted lines of "reference, description, amount". The amount is optional; further commas belong to the description. */
    public static Parsed parse(String text) {
        List<Line> lines = new ArrayList<>();
        List<String> problems = new ArrayList<>();
        if (text == null || text.isBlank()) { problems.add("Paste at least one line"); return new Parsed(lines, problems); }
        String[] raw = text.split("\\R");
        int n = 0;
        for (int i = 0; i < raw.length; i++) {
            String l = raw[i];
            if (l.isBlank()) continue;
            if (++n > MAX_ITEMS) { problems.add("Too many lines (" + MAX_ITEMS + " at most)"); break; }
            String[] p = l.indexOf('\t') >= 0 ? l.split("\t", 3) : l.split(",", 3);
            String ref = p[0].trim();
            if (ref.isEmpty()) { problems.add("Line " + (i + 1) + ": the reference is empty"); continue; }
            if (ref.length() > 200) { problems.add("Line " + (i + 1) + ": the reference is too long"); continue; }
            BigDecimal amount = null;
            if (p.length == 3 && !p[2].isBlank()) {
                try { amount = new BigDecimal(p[2].trim().replace(" ", "")); }
                catch (NumberFormatException e) { problems.add("Line " + (i + 1) + ": the amount is not a number"); continue; }
            }
            lines.add(new Line(ref, p.length >= 2 && !p[1].isBlank() ? p[1].trim() : null, amount));
        }
        return new Parsed(lines, problems);
    }

    /** An exception needs the note; a clean result may carry one. */
    public static String resultProblem(String result, String note) {
        if (!"NO_EXCEPTION".equals(result) && !"EXCEPTION".equals(result) && !"PENDING".equals(result)) return "Choose a result";
        if ("EXCEPTION".equals(result) && (note == null || note.isBlank())) return "Describe the exception";
        if (note != null && note.length() > 5000) return "The note is too long (5 000 characters at most)";
        return null;
    }

    /** Completing needs every item tested, at least one item, and the conclusion. */
    public static String completeProblem(String status, int items, int pending, String conclusion) {
        String p = openProblem(status);
        if (p != null) return p;
        if (items == 0) return "Add the items selected before completing the sample";
        if (pending > 0) return "Test every item first (" + pending + " not yet tested)";
        if (conclusion == null || conclusion.isBlank()) return "Record the conclusion";
        if (conclusion.length() > 10_000) return "The conclusion is too long (10 000 characters at most)";
        return null;
    }

    /** Share of the population value the sample covers, in percent to one decimal; null if either figure is missing or the population is nil. */
    public static BigDecimal coveragePercent(BigDecimal sampleValue, BigDecimal populationValue) {
        if (sampleValue == null || populationValue == null || populationValue.signum() == 0) return null;
        return sampleValue.multiply(BigDecimal.valueOf(100)).divide(populationValue, 1, RoundingMode.HALF_UP);
    }

    /** Exceptions as a share of items tested, in percent to one decimal; null when nothing is tested. */
    public static BigDecimal exceptionRate(int exceptions, int tested) {
        if (tested == 0) return null;
        return BigDecimal.valueOf(exceptions * 100L).divide(BigDecimal.valueOf(tested), 1, RoundingMode.HALF_UP);
    }
}
