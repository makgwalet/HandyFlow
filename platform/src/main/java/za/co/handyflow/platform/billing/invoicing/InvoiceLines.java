package za.co.handyflow.platform.billing.invoicing;

import za.co.handyflow.platform.admin.TierBillingFacade.Terms;
import za.co.handyflow.platform.billing.invoicing.BillingLine.Every;
import za.co.handyflow.platform.billing.invoicing.BillingLine.Kind;
import za.co.handyflow.platform.billing.invoicing.BillingState.Held;
import za.co.handyflow.platform.billing.invoicing.BillingState.Started;
import za.co.handyflow.platform.billing.invoicing.BillingState.TierDelta;
import za.co.handyflow.platform.billing.invoicing.BillingState.Units;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Turns a company's {@link BillingState} into invoice lines. Pure: the invoice, the preview and the next-charge figure all come from here. */
public final class InvoiceLines {

    public static final String PLATFORM = "platform";
    static final DateTimeFormatter MONTH = DateTimeFormatter.ofPattern("MMMM yyyy", Locale.ENGLISH);

    private InvoiceLines() {}

    /** The invoice for a month: that month in advance, last month's extra units and workers, and anything started or upgraded since that was not charged. */
    public static List<BillingLine> monthly(BillingState s, YearMonth month) {
        List<BillingLine> lines = new ArrayList<>(recurring(s, month, false));
        s.counted().forEach(c -> units(c, lines));
        workers(s.workers(), month.minusMonths(1), lines);
        lines.addAll(owed(s, month.plusMonths(1).atDay(1)));
        return lines;
    }

    /**
     * What repeats every month or year. {@code everything} includes modules that started this month and yearly prices that are not due now;
     * it is what the company pays from the next period on.
     */
    public static List<BillingLine> recurring(BillingState s, YearMonth month, boolean everything) {
        LocalDate first = month.atDay(1), next = month.plusMonths(1).atDay(1);
        List<BillingLine> lines = new ArrayList<>();
        Terms tier = s.terms().get(PLATFORM);
        if (tier != null && due(tier, month, everything)) {
            lines.add(BillingLine.full(Kind.PLATFORM, PLATFORM, tier.tierCode(), "HandyFlow " + tier.tierName() + everyText(tier), 1, tier.amount(), tier.amount(),
                    every(tier), from(tier, first), to(tier, next), tier.subscriptionId()));
        }
        int priced = pricedModules(s);
        for (Held m : s.modules()) {
            if (m.trial()) {
                if (!everything) lines.add(BillingLine.full(Kind.TRIAL, m.key(), null, m.name() + " (trial)", 1, BigDecimal.ZERO, BigDecimal.ZERO, Every.MONTH, first, next, null));
                continue;
            }
            Terms t = s.terms().get(m.key());
            if (t == null && !m.sold()) continue;   // the free core is charged only on a tier with a price
            // Started this month or later: charged by the day, see owed()
            if (!everything && m.since() != null && !m.since().isBefore(first)) continue;
            BigDecimal amount = amount(m, t);
            if (amount.signum() == 0 || (t != null && !due(t, month, everything))) continue;
            lines.add(moduleLine(m, t, amount, first, next).less(s.discounts().best(m.key(), priced, m.locked())));
        }
        Units seats = s.seats();
        if (seats != null && seats.unitPrice() != null) {
            int extra = InvoiceMath.extra(seats.used(), seats.included());
            if (extra > 0) lines.add(BillingLine.full(Kind.SEATS, null, null, "Extra seats (" + seats.used() + " in use, " + seats.included() + " included" + (seats.note() == null ? "" : "; " + seats.note()) + ")", extra,
                    seats.unitPrice(), seats.unitPrice().multiply(BigDecimal.valueOf(extra)), Every.MONTH, first, next, null));
        }
        return lines;
    }

    /** One-off lines for days and upgrades not charged yet that began before {@code before}. */
    public static List<BillingLine> owed(BillingState s, LocalDate before) {
        List<BillingLine> lines = new ArrayList<>();
        int priced = pricedModules(s);
        for (Started x : s.started()) {
            if (!x.from().isBefore(before)) continue;
            BigDecimal due = InvoiceMath.prorate(x.full(), x.from(), x.periodStart(), x.periodEnd());
            if (due.signum() == 0) continue;
            boolean yearly = x.periodStart().plusYears(1).equals(x.periodEnd());
            String text = x.name() + (x.tierName() == null ? "" : " \u2013 " + x.tierName()) + ": " + (yearly ? "one year from " + x.from() : days(x.from(), x.periodStart(), x.periodEnd()));
            lines.add(BillingLine.full(Kind.PRORATION, x.moduleKey(), x.tierCode(), text, 1, due, due, yearly ? Every.YEAR : Every.ONCE, x.from(), x.periodEnd(), x.id())
                    .less(s.discounts().best(x.moduleKey(), priced, x.locked())));
        }
        for (TierDelta d : s.tierDeltas()) {
            if (!d.from().isBefore(before) || d.amount().signum() == 0) continue;
            Held m = s.modules().stream().filter(h -> h.key().equals(d.moduleKey())).findFirst().orElse(null);
            String name = PLATFORM.equals(d.moduleKey()) ? "HandyFlow" : m == null ? d.moduleKey() : m.name();
            BillingLine line = BillingLine.full(Kind.PRORATION, d.moduleKey(), null, name + ", change to " + d.tierName() + ": " + days(d.from(), d.periodStart(), d.periodEnd()),
                    1, d.amount(), d.amount(), Every.ONCE, d.from(), d.periodEnd(), d.id());
            lines.add(m == null ? line : line.less(s.discounts().best(m.key(), priced, m.locked())));
        }
        return lines;
    }

    /** Modules the company pays for, whichever month they are charged in. The volume ladder counts these. */
    public static int pricedModules(BillingState s) {
        return (int) s.modules().stream().filter(m -> !m.trial() && (m.sold() || s.terms().containsKey(m.key())) && amount(m, s.terms().get(m.key())).signum() > 0).count();
    }

    static String days(LocalDate from, LocalDate start, LocalDate end) {
        return ChronoUnit.DAYS.between(from, end) + " of " + ChronoUnit.DAYS.between(start, end) + " days";
    }

    /** Never discounted, and always a line of its own beside the tier. */
    private static void units(BillingState.Counted c, List<BillingLine> lines) {
        int extra = InvoiceMath.extra(c.used(), c.included());
        LocalDate first = c.month().atDay(1), next = c.month().plusMonths(1).atDay(1);
        BigDecimal due = InvoiceMath.prorate(c.unitPrice().multiply(BigDecimal.valueOf(extra)), c.from(), first, next);
        if (due.signum() == 0) return;
        lines.add(BillingLine.full(Kind.UNITS, c.moduleKey(), c.tierCode(), c.name() + ": extra " + c.units() + " in " + c.month().format(MONTH) + " (" + c.used() + " counted, " + c.included() + " included" + (c.from().isAfter(first) ? ", " + days(c.from(), first, next) : "") + ")",
                extra, c.unitPrice(), due, Every.ONCE, first, next, c.id()));
    }

    private static void workers(Units w, YearMonth month, List<BillingLine> lines) {
        if (w == null || w.unitPrice() == null) return;
        int extra = InvoiceMath.extra(w.used(), w.included());
        if (extra > 0) lines.add(BillingLine.full(Kind.WORKERS, null, null, "Extra active workers in " + month.format(MONTH) + " (" + w.used() + " active, " + (w.included() == null ? 0 : w.included()) + " included)",
                extra, w.unitPrice(), w.unitPrice().multiply(BigDecimal.valueOf(extra)), Every.ONCE, month.atDay(1), month.plusMonths(1).atDay(1), null));
    }

    private static BillingLine moduleLine(Held m, Terms t, BigDecimal amount, LocalDate first, LocalDate next) {
        if (t == null) return BillingLine.full(Kind.MODULE, m.key(), null, m.name(), 1, amount, amount, Every.MONTH, first, next, null);
        String units = t.unitAmount() == null || t.quantity() == null || InvoiceMath.extra(t.quantity(), t.unitsIncluded()) == 0 ? ""
                : ", " + InvoiceMath.extra(t.quantity(), t.unitsIncluded()) + " x R" + t.unitAmount().toPlainString() + " per " + t.unitName();
        return BillingLine.full(Kind.MODULE, m.key(), t.tierCode(), m.name() + tierText(t) + units + everyText(t), 1, amount, amount, every(t), from(t, first), to(t, next), t.subscriptionId());
    }

    private static BigDecimal amount(Held m, Terms t) { return t != null ? t.amount() : m.price() == null ? BigDecimal.ZERO : m.price(); }

    private static String tierText(Terms t) { return t == null ? "" : " \u2013 " + t.tierName(); }

    private static String everyText(Terms t) { return t.annual() ? " (one year)" : ""; }

    private static Every every(Terms t) { return t.annual() ? Every.YEAR : Every.MONTH; }

    private static LocalDate from(Terms t, LocalDate first) { return t.annual() ? t.periodStart() : first; }

    private static LocalDate to(Terms t, LocalDate next) { return t.annual() ? t.periodEnd() : next; }

    /** A monthly price is due every month, a yearly one in the month its year begins. A year that began later than the 1st was charged on the day (owed()). */
    private static boolean due(Terms t, YearMonth month, boolean everything) {
        if (everything || !t.annual()) return true;
        return YearMonth.from(t.periodStart()).equals(month) && (t.periodStart().getDayOfMonth() == 1 || !t.firstYear());
    }
}
