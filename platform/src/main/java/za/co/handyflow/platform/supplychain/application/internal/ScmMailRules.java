package za.co.handyflow.platform.supplychain.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** SC-5: wording for the emails a company sends its suppliers. Pure. */
public final class ScmMailRules {
    private ScmMailRules() {}

    private static final DateTimeFormatter DAY = DateTimeFormatter.ofPattern("d MMMM yyyy", Locale.ENGLISH);

    /** "R 12 345.50" for rand (or no currency), "USD 12 345.50" for the rest. Space for thousands, point for cents. */
    public static String money(BigDecimal amount, String currency) {
        if (amount == null) return "";
        DecimalFormatSymbols sy = new DecimalFormatSymbols(Locale.ENGLISH);
        sy.setGroupingSeparator('\u00A0');
        String n = new DecimalFormat("#,##0.00", sy).format(amount.setScale(2, RoundingMode.HALF_UP));
        boolean rand = currency == null || currency.isBlank() || "ZAR".equalsIgnoreCase(currency.trim());
        return (rand ? "R" : currency.trim().toUpperCase(Locale.ROOT)) + "\u00A0" + n;
    }

    public static String day(LocalDate d) { return d == null ? "" : DAY.format(d); }

    public static String poSubject(String poNumber, String company) {
        return "Purchase order " + poNumber + (company == null || company.isBlank() ? "" : " from " + company.trim());
    }

    public static String rfqSubject(String rfqNumber, String title) {
        return "Request for quotation " + rfqNumber + (title == null || title.isBlank() ? "" : " — " + title.trim());
    }
}
