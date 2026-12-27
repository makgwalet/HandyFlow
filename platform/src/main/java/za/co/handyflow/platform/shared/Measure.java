package za.co.handyflow.platform.shared;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * One figure that answers a question somebody acts on, with everything that is needed to trust it: the question, where it comes from, how it is counted, its unit, whom it
 * covers and the records behind it. A module writes its measures down in a {@link MeasureSource}; the measures module does the rest.
 * <p>
 * There is one query, {@link #rows}. It gives the records. The figure is the sum over exactly those records, so the figure and its list cannot disagree.
 * It gives these columns, and one more for each of {@link #columns}:
 * <pre>
 * row_id  text     which record; unique in the list
 * day     date     the day it belongs to; never null. In a list for a period, inside the period
 * place   uuid     the depot or branch; null when it has none (then a person who is limited to places does not see it)
 * part    text     the group it is shown in, such as the product
 * a, b    numeric  what is added up, see {@link Sum}
 * link    text     the page of the record, or null
 * </pre>
 * Words that are filled in: {@code :tenant :zone :now :today :from :to} (days, both included), {@code :start :end} (the same as moments, the end not included) and
 * {@code {in:column}} (the depot or branch is one that this person may see).
 */
public final class Measure {

    public enum Kind { OPERATIONAL, FINANCIAL, MANAGEMENT, COMPLIANCE }

    public enum Unit { COUNT, MONEY, PERCENT, DAYS, LITRES, RAND_A_LITRE }

    /** NOW: as it is at this moment. RANGE: what happened in a period. TO_DATE: what has built up by the end of the period. */
    public enum Period { NOW, RANGE, TO_DATE }

    /** How the figure follows from the records. PERCENT_OF_BASE is the sum of a as a part of {@link #base}. */
    public enum Sum { COUNT, A, A_PER_B, SMALLEST_A, PERCENT_OF_BASE }

    /** Whom it covers. A person who may see some depots or branches sees those. Records without a depot or branch are for people who cover the whole company. */
    public enum Scope { DEPOT, BRANCH, WHOLE_COMPANY }

    /** Whether more is better, for the colour of a change. */
    public enum Good { MORE, LESS, NEITHER }

    public enum Shown { TEXT, DAY, MOMENT, MONEY, NUMBER, PERCENT }

    /** @param needs one of these rights, or the column is left out; empty: whoever may see the measure */
    public record Column(String name, String label, Shown shown, Set<String> needs) {}

    /** For a measure that a module already works out in Java. The maps have the columns described above; places is null when there is no limit. */
    @FunctionalInterface
    public interface Rows { List<Map<String, Object>> of(TenantId tenant, LocalDate today, Set<UUID> places); }

    public final String key, module, name;
    private String question = "", source = "", counted = "", rows, recorded, base, target, screen, noData = "No data yet";
    private Kind kind = Kind.OPERATIONAL;
    private Unit unit = Unit.COUNT;
    private Period period = Period.NOW;
    private Scope scope = Scope.WHOLE_COMPANY;
    private Sum sum = Sum.COUNT;
    private Good good = Good.NEITHER;
    private Rows list;
    private String partName;
    private int rank = 100;
    private boolean oldestFirst, heavy, wholePrevious;
    private final List<Set<String>> rights = new ArrayList<>();
    private final List<Column> columns = new ArrayList<>();
    private List<String> partOrder = List.of();

    /** @param key the module and a word, such as "fuel.margin". It is saved in home pages and schedules, so it never changes */
    public Measure(String key, String name) {
        if (!key.matches("[a-z]+\\.[a-z0-9-]{2,40}")) throw new IllegalArgumentException("A measure key is module.word: " + key);
        this.key = key; this.module = key.substring(0, key.indexOf('.')); this.name = name;
    }

    public Measure question(String v) { question = v; return this; }
    /** Which records it reads, and how it counts them, in words for the people who use it. */
    public Measure source(String records, String how) { source = records; counted = how; return this; }
    public Measure is(Kind k, Unit u, Period p, Scope s, Sum how, Good g) { kind = k; unit = u; period = p; scope = s; sum = how; good = g; return this; }
    /** One of these rights. Called twice: one of these and one of those. */
    public Measure needs(String... oneOf) { rights.add(Set.of(oneOf)); return this; }
    public Measure rows(String sql) { rows = sql; return this; }
    public Measure rows(Rows java) { list = java; return this; }
    /** A query that gives a line when there was anything to count at all. Without a line the answer is "no data", not zero. */
    public Measure recorded(String sql, String what) { recorded = sql; noData = what; return this; }
    /** One number: what the sum is a part of. */
    public Measure base(String sql) { base = sql; return this; }
    /** One number: what it should have been. */
    public Measure target(String sql) { target = sql; return this; }
    public Measure column(String column, String label, Shown shown, String... needs) { columns.add(new Column(column, label, shown, Set.of(needs))); return this; }
    /** What the groups are called, such as "Product"; and their order when that is not the largest first. */
    public Measure parts(String called, String... order) { partName = called; partOrder = List.of(order); return this; }
    /** The page of the module on which something is done about it. */
    public Measure screen(String path) { screen = path; return this; }
    /** The place among all measures on a home page that nobody arranged. Lower comes first. */
    public Measure rank(int r) { rank = r; return this; }
    public Measure oldestFirst() { oldestFirst = true; return this; }
    /** Daily sums are kept, because the records are too many to add up each time. The tables behind it need the triggers of V1538. */
    public Measure heavy() { heavy = true; return this; }
    /** This month so far is compared with all of last month. For things that happen once in a month, such as paying salaries. */
    public Measure comparedWithWholePeriod() { wholePrevious = true; return this; }

    public String question() { return question; }
    public String source() { return source; }
    public String counted() { return counted; }
    public String rows() { return rows; }
    public Rows list() { return list; }
    public String recorded() { return recorded; }
    public String base() { return base; }
    public String target() { return target; }
    public String screen() { return screen; }
    public String noData() { return noData; }
    public Kind kind() { return kind; }
    public Unit unit() { return unit; }
    public Period period() { return period; }
    public Scope scope() { return scope; }
    public Sum sum() { return sum; }
    public Good good() { return good; }
    public String partName() { return partName; }
    public List<String> partOrder() { return partOrder; }
    public int rank() { return rank; }
    public boolean isOldestFirst() { return oldestFirst; }
    public boolean isHeavy() { return heavy; }
    public boolean wholePrevious() { return wholePrevious; }
    public List<Set<String>> rights() { return rights; }
    public List<Column> columns() { return columns; }

    public boolean allowed(Set<String> held) { return !rights.isEmpty() && rights.stream().allMatch(any -> any.stream().anyMatch(held::contains)); }

    /** What is missing or cannot work. Checked when the server starts. */
    public List<String> problems() {
        List<String> out = new ArrayList<>();
        if (question.isBlank() || !question.endsWith("?")) out.add("a question");
        if (source.isBlank() || counted.isBlank()) out.add("where it comes from and how it is counted");
        if (rights.isEmpty()) out.add("a right");
        if ((rows == null) == (list == null)) out.add("one way to get its records");
        if (rows != null && recorded == null) out.add("a way to tell no data from zero");
        if (columns.isEmpty()) out.add("columns for its list");
        if (screen == null) out.add("a page of the module");
        if (sum == Sum.PERCENT_OF_BASE && base == null) out.add("the base of the percentage");
        if (heavy && (rows == null || sum == Sum.SMALLEST_A || sum == Sum.PERCENT_OF_BASE || period == Period.NOW)) out.add("a sum that can be kept by day");
        return out;
    }
}
