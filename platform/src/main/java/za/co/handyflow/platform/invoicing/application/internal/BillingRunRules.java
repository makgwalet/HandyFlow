package za.co.handyflow.platform.invoicing.application.internal;

import java.time.LocalDate;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Bulk billing runs (chunk 97): limits, the invoice title for each customer, and what an error says. Pure rules. */
public final class BillingRunRules {

    public static final int MAX_CUSTOMERS = 200;
    public static final int MAX_LINES = 50;

    public static final String DRAFT = "DRAFT";
    public static final String ISSUED = "ISSUED";
    public static final String HELD = "HELD";     // issue was asked for but the invoice needs approval first
    public static final String FAILED = "FAILED";

    private BillingRunRules() {}

    /** The customers once each, in the order given; nulls dropped. */
    public static List<UUID> distinct(List<UUID> ids) {
        if (ids == null) return List.of();
        LinkedHashSet<UUID> set = new LinkedHashSet<>();
        for (UUID id : ids) if (id != null) set.add(id);
        return new ArrayList<>(set);
    }

    /** Null when the run can start. */
    public static String problem(UUID runKey, String title, List<UUID> customers, int lineCount) {
        if (runKey == null) return "The run needs a key. Reload the page and try again.";
        if (title == null || title.isBlank()) return "Give the invoices a title.";
        if (title.trim().length() > 255) return "The title can be at most 255 characters.";
        List<UUID> c = distinct(customers);
        if (c.isEmpty()) return "Choose at least one customer.";
        if (c.size() > MAX_CUSTOMERS) return "A run can bill at most " + MAX_CUSTOMERS + " customers. Split it into more than one run.";
        if (lineCount <= 0) return "Add at least one line.";
        if (lineCount > MAX_LINES) return "A run can have at most " + MAX_LINES + " lines.";
        return null;
    }

    /** {month} becomes "November 2026" and {customer} the customer's name; at most 255 characters. */
    public static String title(String template, String customerName, LocalDate today) {
        String month = today.getMonth().getDisplayName(TextStyle.FULL, Locale.ENGLISH) + " " + today.getYear();
        String t = (template == null ? "" : template.trim()).replace("{month}", month).replace("{customer}", customerName == null ? "" : customerName.trim());
        t = t.replaceAll("\\s+", " ").trim();
        return t.length() > 255 ? t.substring(0, 255) : t;
    }

    /** A short, plain reason for the screen. */
    public static String errorText(Exception e) {
        String m = e == null ? null : e.getMessage();
        if (m == null || m.isBlank()) return e == null ? "Unknown error" : e.getClass().getSimpleName();
        m = m.replaceAll("\\s+", " ").trim();
        return m.length() > 300 ? m.substring(0, 300) : m;
    }
}
