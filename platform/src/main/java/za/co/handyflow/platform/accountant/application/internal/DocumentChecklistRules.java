package za.co.handyflow.platform.accountant.application.internal;

import java.util.*;

/**
 * A starting checklist of the documents a practice usually needs from a client for a financial year, and a simple
 * file-name matcher. Pure, so it is tested without Spring.
 * <p>
 * This is a prompt for the preparer, not tax advice: which documents a given client really needs depends on their
 * circumstances, and the practice should adjust what it asks for. The matcher looks only at words in a file name or a
 * request line. It does not read the contents of any document.
 */
public final class DocumentChecklistRules {
    private DocumentChecklistRules() {}

    public static final String RECEIVED = "RECEIVED", REQUESTED = "REQUESTED", MISSING = "MISSING";

    public record Item(String key, String label, List<String> keywords) {}
    public record Row(String key, String label, String status, String evidence) {}

    private static Item i(String key, String label, String... kw) { return new Item(key, label, List.of(kw)); }

    private static final Item BANK = i("BANK_STATEMENTS", "Bank statements for every account for the year", "bank statement", "bank stmt", "statement");
    private static final Item SALES = i("SALES_INVOICES", "Sales invoices or a record of income received", "sales invoice", "sales", "income");
    private static final Item PURCHASES = i("SUPPLIER_INVOICES", "Supplier invoices and receipts for expenses", "supplier invoice", "expense", "receipt", "purchases");
    private static final Item PAYROLL = i("PAYROLL", "Payroll records, payslips and the employer returns, if you employ staff", "payroll", "payslip", "emp201", "uif");
    private static final Item LOANS = i("LOANS", "Loan agreements and statements", "loan", "loan agreement", "finance agreement");
    private static final Item ASSETS = i("ASSETS", "Invoices for assets bought or sold in the year", "asset", "vehicle", "equipment");
    private static final Item PRIOR_AFS = i("PRIOR_YEAR", "Last year's financial statements and tax assessment", "prior year", "afs", "financial statements", "assessment", "itr34", "notice of assessment");
    private static final Item VAT = i("VAT_RETURNS", "VAT returns submitted for the year and the workings", "vat201", "vat return", "vat");
    private static final Item IRP5 = i("IRP5", "IRP5 or IT3(a) from each employer", "irp5", "it3a", "it3(a)");
    private static final Item MEDICAL = i("MEDICAL_AID", "Medical aid tax certificate", "medical aid", "medical scheme", "medical certificate");
    private static final Item RA = i("RETIREMENT", "Retirement annuity or pension contribution certificate", "retirement", "annuity", "pension");
    private static final Item INVESTMENT = i("INVESTMENTS", "Interest, dividend and investment tax certificates (IT3(b), IT3(c))", "it3b", "it3(b)", "it3c", "it3(c)", "interest", "dividend", "investment");
    private static final Item RENTAL = i("RENTAL", "Rental income and expenses, if you let out property", "rental", "lease", "tenant");
    private static final Item LOGBOOK = i("LOGBOOK", "Travel logbook, if you claim for a vehicle", "logbook", "log book", "travel");
    private static final Item DONATIONS = i("DONATIONS", "Section 18A donation receipts", "18a", "donation");
    private static final Item TRUST_DEED = i("TRUST_DEED", "Trust deed and any amendments", "trust deed", "deed");
    private static final Item RESOLUTIONS = i("RESOLUTIONS", "Trustee or director resolutions for the year", "resolution", "minutes");
    private static final Item DISTRIBUTIONS = i("DISTRIBUTIONS", "Record of distributions to beneficiaries", "distribution", "beneficiar");
    private static final Item CONSTITUTION = i("CONSTITUTION", "Constitution and records of members or donors", "constitution", "members", "donors");

    private static final List<Item> BUSINESS = List.of(BANK, SALES, PURCHASES, PAYROLL, LOANS, ASSETS, PRIOR_AFS);
    private static final List<Item> PERSON = List.of(IRP5, MEDICAL, RA, INVESTMENT, RENTAL, LOGBOOK, DONATIONS, BANK, PRIOR_AFS);

    /** The starting list for this kind of client. A VAT-registered client also gets the VAT returns line. */
    public static List<Item> checklistFor(String entityType, boolean vatRegistered) {
        List<Item> base = new ArrayList<>();
        switch (entityType == null ? "OTHER" : entityType) {
            case "INDIVIDUAL", "ARTIST" -> base.addAll(PERSON);
            case "TRUST" -> base.addAll(List.of(TRUST_DEED, RESOLUTIONS, BANK, DISTRIBUTIONS, INVESTMENT, PRIOR_AFS));
            case "NPO" -> base.addAll(List.of(CONSTITUTION, BANK, DONATIONS, PURCHASES, RESOLUTIONS, PRIOR_AFS));
            default -> base.addAll(BUSINESS);   // PTY_LTD, CC, SOLE_PROP, PARTNERSHIP, TRADER, FOREIGN, OTHER
        }
        if (vatRegistered) base.add(VAT);
        return base;
    }

    /** Lower-case, with separators turned into spaces, so "Bank_Statement-Jan.pdf" and "bank statement jan" compare alike. */
    public static String normalise(String s) {
        if (s == null) return "";
        return s.toLowerCase(Locale.ROOT).replaceAll("\\.[a-z0-9]{2,4}$", "").replaceAll("[_\\-.]+", " ").replaceAll("\\s+", " ").trim();
    }

    /** Which checklist item a file name or request line most likely means: the one with the longest keyword it contains. Null if none. */
    public static String classify(String text, List<Item> items) {
        String t = normalise(text);
        String best = null;
        int bestLen = 0;
        for (Item item : items)
            for (String k : item.keywords()) {
                String kk = normalise(k);
                if (!kk.isEmpty() && t.contains(kk) && kk.length() > bestLen) { best = item.key(); bestLen = kk.length(); }
            }
        return best;
    }

    /**
     * Each item is RECEIVED when a file in the year's folders names it or a request line for it has been completed,
     * REQUESTED when an open request line names it, otherwise MISSING.
     */
    public static List<Row> coverage(List<Item> items, List<String> fileNames, List<String> openRequestLines, List<String> completedRequestLines) {
        Map<String, String> fileHit = new HashMap<>(), doneHit = new HashMap<>(), openHit = new HashMap<>();
        for (String f : fileNames) { String k = classify(f, items); if (k != null) fileHit.putIfAbsent(k, f); }
        for (String l : completedRequestLines) { String k = classify(l, items); if (k != null) doneHit.putIfAbsent(k, l); }
        for (String l : openRequestLines) { String k = classify(l, items); if (k != null) openHit.putIfAbsent(k, l); }
        List<Row> rows = new ArrayList<>();
        for (Item item : items) {
            if (fileHit.containsKey(item.key())) rows.add(new Row(item.key(), item.label(), RECEIVED, "File: " + fileHit.get(item.key())));
            else if (doneHit.containsKey(item.key())) rows.add(new Row(item.key(), item.label(), RECEIVED, "Request completed: " + doneHit.get(item.key())));
            else if (openHit.containsKey(item.key())) rows.add(new Row(item.key(), item.label(), REQUESTED, "Asked for: " + openHit.get(item.key())));
            else rows.add(new Row(item.key(), item.label(), MISSING, null));
        }
        return rows;
    }

    /** The default financial year to look at: the latest one that has ended. */
    public static int defaultYear(int yearEndMonth, java.time.LocalDate today) {
        int containing = EngagementRules.financialYearOf(yearEndMonth, today.getYear(), today.getMonthValue());
        return EngagementRules.end(yearEndMonth, containing).isBefore(today) ? containing : containing - 1;
    }
}
