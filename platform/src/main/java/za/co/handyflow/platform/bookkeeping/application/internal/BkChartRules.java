package za.co.handyflow.platform.bookkeeping.application.internal;

import java.util.*;
import java.util.regex.Pattern;

/** Adding accounts to a client's chart from a template or an imported list. Add-only: an account that already exists is never changed. Pure checks. */
public final class BkChartRules {
    private BkChartRules() {}

    public static final int MAX_ROWS = 1000;
    private static final Pattern CODE = Pattern.compile("^[A-Za-z0-9._/-]{1,20}$");
    private static final Map<String, String> DEFAULT_SUBTYPE = Map.of("ASSET", "CURRENT_ASSET", "LIABILITY", "CURRENT_LIABILITY", "EQUITY", "EQUITY",
            "REVENUE", "OPERATING_REVENUE", "EXPENSE", "OPERATING_EXPENSE");

    public record Row(String code, String name, String type, String subtype) {}
    public record Item(String code, String name, String type, String subtype) {}
    public record Result(List<Item> toAdd, List<String> alreadyThere, List<String> problems) {
        public boolean ready() { return problems.isEmpty() && !toAdd.isEmpty(); }
    }

    /** Maps the type words other packages use onto the five types, or null when it cannot tell. */
    public static String normaliseType(String raw) {
        if (raw == null) return null;
        String t = raw.trim().toUpperCase().replace('-', ' ').replace('_', ' ').replaceAll("\\s+", " ");
        return switch (t) {
            case "ASSET", "ASSETS", "BANK", "CURRENT ASSET", "CURRENT ASSETS", "FIXED ASSET", "FIXED ASSETS", "NON CURRENT ASSET", "NON CURRENT ASSETS", "INVENTORY", "RECEIVABLE" -> "ASSET";
            case "LIABILITY", "LIABILITIES", "CURRENT LIABILITY", "CURRENT LIABILITIES", "NON CURRENT LIABILITY", "NON CURRENT LIABILITIES", "LONG TERM LIABILITY", "PAYABLE" -> "LIABILITY";
            case "EQUITY", "CAPITAL", "RESERVES", "OWNERS EQUITY" -> "EQUITY";
            case "REVENUE", "INCOME", "SALES", "TURNOVER", "OTHER INCOME" -> "REVENUE";
            case "EXPENSE", "EXPENSES", "COST OF SALES", "COST OF GOODS SOLD", "DIRECT COSTS", "OVERHEAD", "OVERHEADS", "OPERATING EXPENSE", "OPERATING EXPENSES" -> "EXPENSE";
            default -> null;
        };
    }

    public static Result check(List<Row> rows, Set<String> existingCodes) {
        List<String> problems = new ArrayList<>(), there = new ArrayList<>();
        List<Item> add = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        int n = 0;
        if (rows != null && rows.size() > MAX_ROWS) problems.add("At most " + MAX_ROWS + " accounts at a time.");
        else for (Row r : rows == null ? List.<Row>of() : rows) {
            n++;
            String code = r.code() == null ? "" : r.code().trim(), name = r.name() == null ? "" : r.name().trim();
            if (code.isEmpty() && name.isEmpty()) continue;
            if (!CODE.matcher(code).matches()) { problems.add("Row " + n + ": the account code \"" + code + "\" must be 1 to 20 letters, numbers, dots, dashes or slashes."); continue; }
            if (name.isEmpty() || name.length() > 255) { problems.add("Row " + n + " (" + code + "): the account needs a name of up to 255 characters."); continue; }
            String type = normaliseType(r.type());
            if (type == null) { problems.add("Row " + n + " (" + code + "): could not tell the account type from \"" + (r.type() == null ? "" : r.type()) + "\". Use Asset, Liability, Equity, Revenue or Expense."); continue; }
            if (!seen.add(code)) { problems.add("Row " + n + ": account " + code + " is listed more than once."); continue; }
            if (existingCodes.contains(code)) { there.add(code); continue; }
            String sub = r.subtype() == null || r.subtype().isBlank() ? DEFAULT_SUBTYPE.get(type) : r.subtype().trim().toUpperCase().replaceAll("[\\s-]+", "_");
            if (sub.length() > 50) { problems.add("Row " + n + " (" + code + "): the subtype is too long."); continue; }
            add.add(new Item(code, name, type, sub));
        }
        if (problems.isEmpty() && add.isEmpty()) problems.add(there.isEmpty() ? "There are no accounts to add." : "Every account is already on this client's chart, so there is nothing to add.");
        return new Result(add, there, problems);
    }
}
