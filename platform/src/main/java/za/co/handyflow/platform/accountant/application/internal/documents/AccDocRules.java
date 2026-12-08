package za.co.handyflow.platform.accountant.application.internal.documents;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The decisions behind the Accountant documents, kept apart from layout so they can be tested on their own.
 */
public final class AccDocRules {

    private AccDocRules() {}

    static final BigDecimal CENT = new BigDecimal("0.01");

    // ── what a fee note is called ─────────────────────────────────────────────

    public record Heading(String title, String legalNote) {}

    /**
     * The title printed on a fee note, so a supply never has two tax invoices:
     * <ul>
     *   <li>a tax invoice was already issued for it (TI-…): <b>FEE NOTE</b>, with a line pointing to that tax invoice;</li>
     *   <li>VAT charged and the practice's VAT registration confirmed: <b>TAX INVOICE</b> (VAT Act s20(4)(a));</li>
     *   <li>otherwise: <b>INVOICE</b>. A VAT figure is still shown if one was charged, but the document does not claim
     *       to be a tax invoice while the registration is unconfirmed.</li>
     * </ul>
     * A tax invoice recorded in the tax-document register is always TAX INVOICE.
     */
    public static Heading invoiceHeading(boolean recordedTaxInvoice, BigDecimal vat, boolean practiceVatRegistered,
                                         String separateTaxInvoiceNumber, String separateTaxInvoiceDate) {
        if (recordedTaxInvoice) return new Heading("Tax invoice", null);
        if (!AccDocKit.blank(separateTaxInvoiceNumber))
            return new Heading("Fee note", "Tax invoice " + separateTaxInvoiceNumber.trim()
                    + (AccDocKit.blank(separateTaxInvoiceDate) ? "" : " dated " + separateTaxInvoiceDate)
                    + " was issued for this fee note. Use the tax invoice for VAT purposes.");
        boolean vatCharged = vat != null && vat.signum() > 0;
        if (vatCharged && practiceVatRegistered) return new Heading("Tax invoice", null);
        return new Heading("Invoice", null);
    }

    // ── status ────────────────────────────────────────────────────────────────

    public record Status(String pill, String tone, String watermark) {}

    /** The pill and watermark for a fee note. OVERDUE is worked out from the due date, not only the stored status. */
    public static Status invoiceStatus(String status, LocalDate due, BigDecimal balance, LocalDate today) {
        String s = status == null ? "" : status.trim().toUpperCase(Locale.ROOT);
        boolean owing = balance != null && balance.signum() > 0;
        boolean late = owing && due != null && today != null && due.isBefore(today);
        return switch (s) {
            case "DRAFT" -> new Status("DRAFT", "neutral", "DRAFT");
            case "WRITTEN_OFF" -> new Status("WRITTEN OFF", "bad", "VOID");
            case "PAID" -> new Status("PAID", "ok", null);
            case "ISSUED" -> new Status(null, null, null);
            case "PARTIAL" -> late ? new Status("OVERDUE · PART PAID", "bad", null) : new Status("PART PAID", "warn", null);
            default -> {
                if (!owing) yield new Status("PAID", "ok", null);
                yield late ? new Status("OVERDUE", "bad", null) : new Status("AWAITING PAYMENT", "neutral", null);
            }
        };
    }

    // ── money ─────────────────────────────────────────────────────────────────

    public static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    public static BigDecimal sum(List<BigDecimal> values) {
        BigDecimal s = BigDecimal.ZERO;
        for (BigDecimal v : values) s = s.add(nz(v));
        return s;
    }

    /** What is still owed: never negative on the page; an overpayment is shown separately as a credit. */
    /** Marks a payment-like entry that is really a credit against the fee note (see acc_fee_note_credits). */
    public static final String CREDIT_METHOD = "CREDIT";

    public static BigDecimal balance(BigDecimal total, BigDecimal paid) {
        BigDecimal b = nz(total).subtract(nz(paid));
        return b.signum() < 0 ? BigDecimal.ZERO : b.setScale(2, RoundingMode.HALF_UP);
    }

    public static BigDecimal credit(BigDecimal total, BigDecimal paid) {
        BigDecimal b = nz(paid).subtract(nz(total));
        return b.signum() > 0 ? b.setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
    }

    /** True when the lines don't add up to the subtotal (a fixed fee over time entries). */
    public static boolean linesDifferFromSubtotal(List<AccDocModels.Item> items, BigDecimal subtotal) {
        if (items.isEmpty()) return true;
        BigDecimal s = BigDecimal.ZERO;
        for (AccDocModels.Item i : items) s = s.add(nz(i.amount()));
        return s.subtract(nz(subtotal)).abs().compareTo(CENT) > 0;
    }

    /** "VAT at 15%" when every line has the same rate, otherwise "VAT". */
    public static String vatLabel(List<AccDocModels.Item> items) {
        BigDecimal rate = null;
        for (AccDocModels.Item i : items) {
            if (i.vatRate() == null) continue;
            if (rate == null) rate = i.vatRate();
            else if (rate.compareTo(i.vatRate()) != 0) return "VAT";
        }
        return rate == null || rate.signum() == 0 ? "VAT" : "VAT at " + pct(rate);
    }

    public static String pct(BigDecimal rate) {
        BigDecimal v = rate.stripTrailingZeros();
        return (v.scale() < 0 ? v.setScale(0) : v).toPlainString() + "%";
    }

    // ── ageing ────────────────────────────────────────────────────────────────

    public static final List<String> BUCKETS = List.of("Current", "1–30 days", "31–60 days", "61–90 days", "Over 90 days");

    /** Index into {@link #BUCKETS}: 0 when not yet due, then by days past the due date. */
    public static int bucket(LocalDate due, LocalDate asOf) {
        long d = due == null || asOf == null ? 0 : ChronoUnit.DAYS.between(due, asOf);
        if (d <= 0) return 0;
        if (d <= 30) return 1;
        if (d <= 60) return 2;
        if (d <= 90) return 3;
        return 4;
    }

    public static BigDecimal[] ageing(List<AccDocModels.OpenItem> items, LocalDate asOf) {
        BigDecimal[] a = new BigDecimal[5];
        java.util.Arrays.fill(a, BigDecimal.ZERO);
        for (AccDocModels.OpenItem i : items) {
            BigDecimal bal = balance(i.total(), i.paid());
            if (bal.signum() == 0) continue;
            int b = bucket(i.due(), asOf);
            a[b] = a[b].add(bal);
        }
        return a;
    }

    /** Running balance after each statement line, starting from the opening balance. */
    public static List<BigDecimal> running(BigDecimal opening, List<AccDocModels.StatementLine> lines) {
        List<BigDecimal> out = new ArrayList<>(lines.size());
        BigDecimal b = nz(opening);
        for (AccDocModels.StatementLine l : lines) {
            b = b.add(nz(l.debit())).subtract(nz(l.credit()));
            out.add(b);
        }
        return out;
    }

    // ── numbers and names ─────────────────────────────────────────────────────

    /** A receipt number that is stable and readable: the fee note number and the payment's position, e.g. FN-2026-0007-R2. */
    public static String receiptNumber(String feeNoteNumber, int paymentOrdinal) {
        return (AccDocKit.blank(feeNoteNumber) ? "RECEIPT" : feeNoteNumber.trim()) + "-R" + Math.max(1, paymentOrdinal);
    }

    /** A download name such as {@code FN-2026-0007 Acme Holdings.pdf}: no path or quote characters, at most 120 characters. */
    public static String fileName(String number, String party) {
        String base = ((number == null ? "" : number.trim()) + " " + (party == null ? "" : party.trim())).trim();
        base = base.replaceAll("[\\\\/:*?\"<>|\\r\\n\\t]+", " ").replaceAll("[^\\p{L}\\p{N} ._()&,'-]", "").replaceAll("\\s+", " ").trim();
        if (base.isEmpty()) base = "document";
        if (base.length() > 116) base = base.substring(0, 116).trim();
        return base + ".pdf";
    }

    /** A Content-Disposition header value that is safe for any file name (ASCII fallback plus RFC 5987 UTF-8). */
    public static String contentDisposition(String fileName) {
        String ascii = fileName.replaceAll("[^\\x20-\\x7E]", "_").replace("\"", "'");
        String encoded = java.net.URLEncoder.encode(fileName, java.nio.charset.StandardCharsets.UTF_8).replace("+", "%20");
        return "attachment; filename=\"" + ascii + "\"; filename*=UTF-8''" + encoded;
    }

    // ── engagement letter ─────────────────────────────────────────────────────

    public record LetterSection(String heading, String body) {}

    private static final Pattern NUMBERED = Pattern.compile("^(\\d{1,2})\\.\\s+(.{2,80})$");

    /**
     * Splits the letter's frozen text into its numbered sections. The header block the text starts with (practice name,
     * date, "To:", the title line) is skipped because the PDF lays those out itself; anything that is not a numbered
     * section is kept as a section without a heading, so no wording is ever dropped.
     */
    public static List<LetterSection> letterSections(String text) {
        List<LetterSection> out = new ArrayList<>();
        if (AccDocKit.blank(text)) return out;
        String[] paras = text.replace("\r\n", "\n").trim().split("\\n\\s*\\n");
        // The header is everything before the first numbered section, and only when the letter has numbered sections.
        int start = 0;
        for (int i = 0; i < paras.length; i++) {
            if (NUMBERED.matcher(paras[i].trim().lines().findFirst().orElse("")).matches()) { start = i; break; }
        }
        for (int i = start; i < paras.length; i++) {
            String p = paras[i].trim();
            if (p.isEmpty()) continue;
            String first = p.lines().findFirst().orElse("");
            Matcher m = NUMBERED.matcher(first);
            if (m.matches()) {
                String body = p.length() > first.length() ? p.substring(first.length()).trim() : "";
                out.add(new LetterSection(m.group(1) + ". " + m.group(2).trim(), body));
            } else {
                out.add(new LetterSection(null, p));
            }
        }
        return out;
    }

    // ── trial balance ─────────────────────────────────────────────────────────

    public static final Map<String, String> TYPE_ORDER = typeOrder();

    private static Map<String, String> typeOrder() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("ASSET", "Assets");
        m.put("LIABILITY", "Liabilities");
        m.put("EQUITY", "Equity");
        m.put("INCOME", "Income");
        m.put("EXPENSE", "Expenses");
        return m;
    }

    public static boolean zeroLine(AccDocModels.TbLine l) {
        return nz(l.opening()).signum() == 0 && nz(l.debits()).signum() == 0 && nz(l.credits()).signum() == 0 && nz(l.closing()).signum() == 0;
    }

    /** Closing balance split into a debit column and a credit column. */
    public static BigDecimal[] drCr(BigDecimal closing) {
        BigDecimal c = nz(closing);
        return c.signum() >= 0 ? new BigDecimal[]{c, BigDecimal.ZERO} : new BigDecimal[]{BigDecimal.ZERO, c.negate()};
    }

    public static LocalDate monthEnd(int year, int month) {
        return LocalDate.of(year, month, 1).plusMonths(1).minusDays(1);
    }

    public static Status yearStatus(String status) {
        String s = status == null ? "OPEN" : status.toUpperCase(Locale.ROOT);
        return switch (s) {
            case "SIGNED_OFF" -> new Status("SIGNED OFF", "ok", null);
            case "REVIEWED" -> new Status("REVIEWED · NOT SIGNED OFF", "warn", "DRAFT");
            case "PREPARED" -> new Status("PREPARED · NOT REVIEWED", "warn", "DRAFT");
            default -> new Status("WORKING PAPER", "neutral", "DRAFT");
        };
    }

    public static Status letterStatus(String status) {
        String s = status == null ? "" : status.toUpperCase(Locale.ROOT);
        return switch (s) {
            case "DRAFT" -> new Status("DRAFT", "neutral", "DRAFT");
            case "ACCEPTED" -> new Status("ACCEPTED", "ok", null);
            case "DECLINED" -> new Status("DECLINED", "bad", "DECLINED");
            case "SUPERSEDED" -> new Status("SUPERSEDED", "neutral", "SUPERSEDED");
            case "ENDED" -> new Status("ENDED", "neutral", "ENDED");
            default -> new Status("AWAITING ACCEPTANCE", "warn", null);
        };
    }
}
