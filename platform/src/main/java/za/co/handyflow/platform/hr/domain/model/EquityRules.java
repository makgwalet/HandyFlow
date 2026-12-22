package za.co.handyflow.platform.hr.domain.model;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The workforce profile: people counted by occupational level, gender and race, with foreign nationals and people with disabilities shown
 * separately. A worksheet to work from, built from what HR has recorded; it is not an Employment Equity form, and which people count as
 * designated, and the levels' exact wording, are for the company's own equity adviser to confirm against the form it files.
 */
public final class EquityRules {

    private EquityRules() {}

    /** Code to label, in the order a profile is read from the top. */
    public static final Map<String, String> LEVELS = levels();

    private static Map<String, String> levels() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("TOP_MANAGEMENT", "Top management");
        m.put("SENIOR_MANAGEMENT", "Senior management");
        m.put("PROFESSIONAL_MID", "Professionally qualified and mid-management");
        m.put("SKILLED_TECHNICAL", "Skilled technical and academically qualified, junior management, supervisors");
        m.put("SEMI_SKILLED", "Semi-skilled and discretionary decision making");
        m.put("UNSKILLED", "Unskilled and defined decision making");
        m.put("TEMPORARY", "Temporary employees");
        return m;
    }

    public static final String NOT_SET = "NOT_SET";
    public static final List<String> RACES = List.of("AFRICAN", "COLOURED", "INDIAN", "WHITE");

    public static String levelProblem(String level) {
        return level == null || level.isBlank() || LEVELS.containsKey(level.trim().toUpperCase()) ? null : "Choose one of the occupational levels.";
    }

    /** A movement report covers at most a year, ending no earlier than it starts. */
    public static String periodProblem(java.time.LocalDate from, java.time.LocalDate to) {
        if (from == null || to == null) return "Give the first and last day of the period.";
        if (to.isBefore(from)) return "The period must end on or after the day it starts.";
        return java.time.temporal.ChronoUnit.DAYS.between(from, to) > 365 ? "The period is at most one year." : null;
    }

    public static String normaliseLevel(String level) { return level == null || level.isBlank() ? null : level.trim().toUpperCase(); }

    /** One person, with the details already decrypted. {@code nationality} blank counts as South African. */
    public record Person(String level, String gender, String race, String nationality, boolean disability) {}

    /** A row of the profile: counts by column. Columns are "AFRICAN_MALE" ... "WHITE_FEMALE", "FOREIGN_MALE", "FOREIGN_FEMALE", "NOT_RECORDED". */
    public record Row(String level, String label, Map<String, Integer> counts, int total, int disabled) {}

    public static final List<String> COLUMNS = columns();

    private static List<String> columns() {
        List<String> c = new ArrayList<>();
        for (String r : RACES) { c.add(r + "_MALE"); c.add(r + "_FEMALE"); }
        c.add("FOREIGN_MALE"); c.add("FOREIGN_FEMALE"); c.add("NOT_RECORDED");
        return List.copyOf(c);
    }

    static boolean foreign(String nationality) {
        if (nationality == null || nationality.isBlank()) return false;
        String n = nationality.trim().toLowerCase();
        return !(n.equals("south african") || n.equals("south africa") || n.equals("za") || n.equals("rsa"));
    }

    private static String sex(String gender) {
        if (gender == null) return null;
        String g = gender.trim().toUpperCase();
        return g.startsWith("M") ? "MALE" : g.startsWith("F") ? "FEMALE" : null;
    }

    /** The column a person is counted in. Someone whose gender (or, for a South African, race) is not recorded goes to NOT_RECORDED. */
    public static String column(Person p) {
        String sex = sex(p.gender());
        if (sex == null) return "NOT_RECORDED";
        if (foreign(p.nationality())) return "FOREIGN_" + sex;
        String race = p.race() == null ? "" : p.race().trim().toUpperCase();
        return RACES.contains(race) ? race + "_" + sex : "NOT_RECORDED";
    }

    /** One row per level (and one for people with no level yet), then a total row. Every person is counted once. */
    public static List<Row> profile(List<Person> people) {
        Map<String, Map<String, Integer>> counts = new LinkedHashMap<>();
        Map<String, Integer> disabled = new LinkedHashMap<>();
        for (String l : LEVELS.keySet()) counts.put(l, empty());
        counts.put(NOT_SET, empty());
        for (String l : counts.keySet()) disabled.put(l, 0);
        for (Person p : people) {
            String level = p.level() != null && LEVELS.containsKey(p.level()) ? p.level() : NOT_SET;
            counts.get(level).merge(column(p), 1, Integer::sum);
            if (p.disability()) disabled.merge(level, 1, Integer::sum);
        }
        List<Row> rows = new ArrayList<>();
        Map<String, Integer> all = empty();
        int allTotal = 0, allDisabled = 0;
        for (var e : counts.entrySet()) {
            int total = e.getValue().values().stream().mapToInt(Integer::intValue).sum();
            rows.add(new Row(e.getKey(), e.getKey().equals(NOT_SET) ? "No level set yet" : LEVELS.get(e.getKey()), e.getValue(), total, disabled.get(e.getKey())));
            e.getValue().forEach((k, v) -> all.merge(k, v, Integer::sum));
            allTotal += total; allDisabled += disabled.get(e.getKey());
        }
        rows.add(new Row("TOTAL", "Total", all, allTotal, allDisabled));
        return rows;
    }

    private static Map<String, Integer> empty() {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (String c : COLUMNS) m.put(c, 0);
        return m;
    }
}
