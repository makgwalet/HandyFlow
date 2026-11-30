package za.co.handyflow.platform.invoicing.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.ResolverStyle;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Checks the rows of an opening-debtors list before any invoice is made. Pure: no database. */
public final class OpeningDebtorsRules {

    public static final int MAX_ROWS = 2000;

    private static final DateTimeFormatter SLASH = DateTimeFormatter.ofPattern("d/M/uuuu").withResolverStyle(ResolverStyle.STRICT);

    private OpeningDebtorsRules() {}

    public record Row(int line, String customer, String invoiceNumber, String invoiceDate, String dueDate, String amount) {}

    public record Checked(int line, String customer, String invoiceNumber, LocalDate invoiceDate, LocalDate dueDate, BigDecimal amount, String problem) {}

    public static LocalDate parseDate(String s) {
        if (s == null || s.isBlank()) return null;
        String t = s.trim();
        try {
            return t.contains("/") ? LocalDate.parse(t, SLASH) : LocalDate.parse(t);
        } catch (Exception e) {
            return null;
        }
    }

    /** "1 234.50", "R1,234.50", "1234,50" and "1234.5" all read as money. Anything else is null. */
    public static BigDecimal parseAmount(String s) {
        if (s == null) return null;
        String t = s.trim().replace("R", "").replace("r", "").replace(" ", "").replace(" ", "");
        if (t.isEmpty()) return null;
        if (t.contains(".")) t = t.replace(",", "");
        else if (t.matches("\\d{1,3}(,\\d{3})+")) t = t.replace(",", "");
        else if (t.matches("\\d+,\\d{1,2}")) t = t.replace(",", ".");
        if (!t.matches("\\d+(\\.\\d+)?")) return null;
        BigDecimal v = new BigDecimal(t);
        if (v.scale() > 2 && v.stripTrailingZeros().scale() > 2) return null;
        return v.setScale(2, RoundingMode.HALF_UP);
    }

    public static List<Checked> check(List<Row> rows, LocalDate today, Set<String> existingNumbers) {
        List<Checked> out = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        Set<String> existing = new HashSet<>();
        if (existingNumbers != null) for (String n : existingNumbers) existing.add(key(n));
        for (Row r : rows) {
            String customer = r.customer() == null ? "" : r.customer().trim();
            String number = r.invoiceNumber() == null ? "" : r.invoiceNumber().trim();
            LocalDate inv = parseDate(r.invoiceDate());
            LocalDate due = parseDate(r.dueDate());
            BigDecimal amount = parseAmount(r.amount());
            String problem = null;
            if (customer.isEmpty()) problem = "Customer name is missing";
            else if (number.isEmpty()) problem = "Invoice number is missing";
            else if (number.length() > 50) problem = "Invoice number is longer than 50 characters";
            else if (!seen.add(key(number))) problem = "Invoice number " + number + " appears more than once in the list";
            else if (existing.contains(key(number))) problem = "Invoice number " + number + " already exists";
            else if (inv == null) problem = "Invoice date is missing or not a date (use 2026-03-31 or 31/03/2026)";
            else if (inv.isAfter(today)) problem = "Invoice date is in the future";
            else if (r.dueDate() != null && !r.dueDate().isBlank() && due == null) problem = "Due date is not a date (use 2026-03-31 or 31/03/2026)";
            else if (due != null && due.isBefore(inv)) problem = "Due date is before the invoice date";
            else if (amount == null) problem = "Amount outstanding is missing or not a number";
            else if (amount.signum() <= 0) problem = "Amount outstanding must be more than zero";
            out.add(new Checked(r.line(), customer, number, inv, due == null ? inv : due, amount, problem));
        }
        return out;
    }

    public static String listProblem(List<Row> rows) {
        if (rows == null || rows.isEmpty()) return "The list has no rows";
        if (rows.size() > MAX_ROWS) return "Import at most " + MAX_ROWS + " invoices at a time";
        return null;
    }

    public static long problems(List<Checked> rows) {
        return rows.stream().filter(c -> c.problem() != null).count();
    }

    public static BigDecimal total(List<Checked> rows) {
        return rows.stream().filter(c -> c.amount() != null).map(Checked::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    private static String key(String n) {
        return n.trim().toUpperCase(Locale.ROOT);
    }
}
