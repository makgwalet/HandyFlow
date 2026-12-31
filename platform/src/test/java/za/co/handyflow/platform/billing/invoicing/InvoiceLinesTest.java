package za.co.handyflow.platform.billing.invoicing;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.admin.TierBillingFacade.Terms;
import za.co.handyflow.platform.billing.invoicing.BillingLine.Kind;
import za.co.handyflow.platform.billing.invoicing.BillingState.Held;
import za.co.handyflow.platform.billing.invoicing.BillingState.Started;
import za.co.handyflow.platform.billing.invoicing.BillingState.TierDelta;
import za.co.handyflow.platform.billing.invoicing.BillingState.Units;
import za.co.handyflow.platform.billing.invoicing.Discounts.Discount;
import za.co.handyflow.platform.billing.invoicing.Discounts.Partner;
import za.co.handyflow.platform.billing.invoicing.Discounts.Step;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** The worked examples of the audit's Pricing and Billing tabs, to the cent, and the rules around them. No database. */
class InvoiceLinesTest {

    static final YearMonth JAN = YearMonth.of(2027, 1);
    static final BigDecimal VAT = d("0.1500");
    static final Discounts LADDER = new Discounts(List.of(new Step(3, d("5")), new Step(5, d("10")), new Step(8, d("15")), new Step(12, d("20"))), List.of());

    static BigDecimal d(String s) { return new BigDecimal(s); }

    /** Builds a company. A module given as "hr", "799", "45", 0, 100 costs R799 plus 100 x R45. */
    static class Company {
        final List<Held> modules = new ArrayList<>();
        final Map<String, Terms> terms = new LinkedHashMap<>();
        final List<Started> started = new ArrayList<>();
        final List<TierDelta> deltas = new ArrayList<>();
        Units seats, workers;
        Discounts discounts = LADDER;

        Company platform(String tier, String price) { terms.put("platform", terms("platform", tier, price, false, "2027-01-01")); return this; }
        Company flat(String key, String price) { modules.add(new Held(key, key, d(price), false, null, true, null)); return this; }
        Company tier(String key, String base) { return tier(key, base, null, 0, 0); }
        Company tier(String key, String base, String perUnit, int included, int quantity) {
            modules.add(new Held(key, key, d("1.00"), false, null, true, null));
            BigDecimal unit = perUnit == null ? null : d(perUnit);
            terms.put(key, new Terms(UUID.randomUUID(), key, "T", "Tier", false, InvoiceMath.price(d(base), unit, included, quantity), "unit", unit, included, quantity, JAN.atDay(1), JAN.plusMonths(1).atDay(1), true));
            return this;
        }
        Company seats(int used, int included, String price) { seats = new Units(used, included, d(price)); return this; }
        Company workers(int used, int included, String price) { workers = new Units(used, included, d(price)); return this; }
        BillingState state() { return new BillingState(UUID.randomUUID(), modules, terms, seats, workers, discounts, started, deltas, VAT); }
        List<BillingLine> lines(YearMonth m) { return InvoiceLines.monthly(state(), m); }
        InvoiceMath.Totals total(YearMonth m) { return InvoiceMath.totals(lines(m), VAT); }
    }

    @Test @DisplayName("Extra units: their own line, no discount, only the days of the first month, and nothing at or under the included number")
    void extraUnits() {
        Company c = new Company().platform("GROWTH", "1299").tier("accountant", "499").flat("fuel", "349").flat("fleet", "499");
        BillingState s = c.state();
        List<BillingState.Counted> counted = List.of(unitsOf("accountant", 23, 20, "2026-12-01"), unitsOf("debt", 25, 25, "2026-12-01"), unitsOf("legal", 3, 1, "2026-12-17"));
        List<BillingLine> lines = InvoiceLines.monthly(new BillingState(s.tenantId(), s.modules(), s.terms(), s.seats(), s.workers(), s.discounts(), s.started(), s.tierDeltas(), s.vatFraction(), counted), JAN);
        List<BillingLine> units = lines.stream().filter(l -> l.kind() == Kind.UNITS).toList();
        assertEquals(2, units.size());
        assertEquals(d("60.00"), units.get(0).net());
        assertEquals(0, units.get(0).discountAmount().signum());
        assertEquals(d("499.00"), lines.stream().filter(l -> l.kind() == Kind.MODULE && l.moduleKey().equals("accountant")).findFirst().orElseThrow().gross());
        assertTrue(lines.stream().anyMatch(l -> l.kind() == Kind.MODULE && l.discountAmount().signum() > 0));
        assertEquals(d("19.35"), units.get(1).net());   // 2 x R20 for 15 of 31 days
        assertTrue(units.get(1).description().contains("(3 counted, 1 included, "), units.get(1).description());
    }

    private static BillingState.Counted unitsOf(String module, int used, int included, String from) {
        return new BillingState.Counted(UUID.randomUUID(), module, module, "T", "units", used, included, d("20.00"), YearMonth.of(2026, 12), LocalDate.parse(from));
    }

    static Terms terms(String key, String tier, String amount, boolean annual, String start) {
        LocalDate from = LocalDate.parse(start);
        return new Terms(UUID.randomUUID(), key, tier, tier, annual, d(amount), null, null, null, null, from, annual ? from.plusYears(1) : from.plusMonths(1), true);
    }

    static void costs(String exVat, String incVat, Company c) {
        InvoiceMath.Totals t = c.total(JAN);
        assertEquals(d(exVat), t.exVat());
        assertEquals(d(incVat), t.incVat());
    }

    // ── Pricing tab: the six customers ───────────────────────────────────────────

    @Test @DisplayName("Sole owner on Starter with Bookings: R343.85 today, R228.85 proposed")
    void soleOwner() {
        costs("299.00", "343.85", new Company().platform("STARTER", "0.00").seats(1, 5, "129").flat("bookings", "299"));
        costs("199.00", "228.85", new Company().platform("STARTER", "0.00").seats(1, 5, "129").tier("bookings", "199"));
    }

    @Test @DisplayName("Five people with Accounting and HR: R1,262.70 today, R860.20 proposed")
    void fivePeople() {
        costs("1098.00", "1262.70", new Company().platform("STARTER", "0").seats(5, 5, "129").flat("accounting", "599").flat("hr", "499"));
        costs("748.00", "860.20", new Company().platform("STARTER", "0").seats(5, 5, "129").tier("accounting", "599").tier("hr", "149"));
    }

    @Test @DisplayName("Fuel distributor on Growth, five modules, 10%: R3,506.93 today, R6,707.15 proposed")
    void fuelDistributor() {
        costs("3049.50", "3506.93", new Company().platform("GROWTH", "1299").seats(12, 20, "59").workers(8, 25, "25")
                .flat("fuel", "349").flat("fleet", "299").flat("hr", "499").flat("accounting", "599").flat("expenses", "199"));
        costs("5832.30", "6707.15", new Company().platform("GROWTH", "1299").seats(12, 20, "59").workers(8, 25, "25")
                .tier("fuel", "2450").tier("fleet", "790").tier("hr", "299", "35", 0, 20).tier("accounting", "599").tier("expenses", "199"));
    }

    @Test @DisplayName("100-person contractor on Business, eight modules, 15%: R6,569.03 today, R13,676.43 proposed")
    void contractor() {
        costs("5712.20", "6569.03", new Company().platform("BUSINESS", "2999").seats(35, 50, "49").workers(65, 100, "19").flat("fleet", "299").flat("hr", "499")
                .flat("accounting", "599").flat("expenses", "199").flat("contracting", "349").flat("earthmoving", "499").flat("supply_chain", "599").flat("tasks", "149"));
        costs("11892.55", "13676.43", new Company().platform("BUSINESS", "2999").seats(35, 50, "49").workers(65, 100, "19").tier("fleet", "0", "79", 0, 30).tier("hr", "799", "45", 0, 100)
                .tier("accounting", "599").tier("expenses", "199").tier("contracting", "349").tier("earthmoving", "499").tier("supply_chain", "999").tier("tasks", "149"));
    }

    @Test @DisplayName("500-person security firm: 10 extra seats and 340 extra workers, never discounted: R14,170.53 today, R40,917.86 proposed")
    void securityFirm() {
        Company today = new Company().platform("BUSINESS", "2999").seats(60, 50, "49").workers(440, 100, "19").flat("security", "349").flat("hr", "499").flat("accounting", "599")
                .flat("fleet", "299").flat("expenses", "199").flat("contracting", "349").flat("desk", "249").flat("training", "249");
        costs("12322.20", "14170.53", today);
        assertEquals(d("490.00"), only(today, Kind.SEATS).net());
        assertEquals(d("6460.00"), only(today, Kind.WORKERS).net());
        assertEquals(d("0.00"), only(today, Kind.WORKERS).discountAmount());
        // The proposal charges guards in the Security price itself, so there is no separate worker line.
        costs("35580.75", "40917.86", new Company().platform("BUSINESS", "2999").seats(60, 50, "49").tier("security", "790", "39", 0, 440).tier("hr", "7500", "15", 0, 500)
                .tier("fleet", "0", "79", 0, 40).tier("accounting", "599").tier("expenses", "199").tier("contracting", "349").tier("desk", "249").tier("training", "249"));
    }

    @Test @DisplayName("2,500-person group: everything except its two extra legal entities (R3,000), which cannot be charged yet")
    void group() {
        // The Pricing tab gives the modules only as one total, R93,097 before 20%. It is spread over twelve here.
        Company c = new Company().platform("ENTERPRISE", "9500").seats(250, 100, "45").workers(1800, 500, "12").tier("m0", "82097");
        for (int i = 1; i < 12; i++) c.tier("m" + i, "1000");
        assertEquals(d("109327.60").subtract(d("3000.00")), c.total(JAN).exVat());
    }

    static BillingLine only(Company c, Kind k) {
        List<BillingLine> l = c.lines(JAN).stream().filter(x -> x.kind() == k).toList();
        assertEquals(1, l.size());
        return l.get(0);
    }

    // ── Rounding and days ────────────────────────────────────────────────────────

    @Test @DisplayName("Billing tab: R350 with 12 of 31 days left is R135.48, R155.80 with VAT")
    void billingTabExample() {
        BigDecimal ex = InvoiceMath.prorate(d("350"), LocalDate.of(2027, 1, 20), JAN.atDay(1), LocalDate.of(2027, 2, 1));
        assertEquals(new InvoiceMath.Totals(d("135.48"), d("20.32"), d("155.80")), InvoiceMath.totals(ex, VAT));
        assertEquals("12 of 31 days", InvoiceLines.days(LocalDate.of(2027, 1, 20), JAN.atDay(1), LocalDate.of(2027, 2, 1)));
        assertEquals(d("1725.00"), InvoiceMath.totals(d("1500"), VAT).incVat());
        assertEquals(d("2127.50"), InvoiceMath.totals(d("1850"), VAT).incVat());
    }

    @Test @DisplayName("February has 28 or 29 days; the first day is the full price and the last day one day")
    void monthLengths() {
        LocalDate feb = LocalDate.of(2027, 2, 1), mar = LocalDate.of(2027, 3, 1);
        assertEquals(d("349.00"), InvoiceMath.prorate(d("349"), feb, feb, mar));
        assertEquals(d("174.50"), InvoiceMath.prorate(d("349"), feb.withDayOfMonth(15), feb, mar));
        assertEquals(d("12.46"), InvoiceMath.prorate(d("349"), feb.withDayOfMonth(28), feb, mar));
        assertEquals(d("12.03"), InvoiceMath.prorate(d("349"), LocalDate.of(2028, 2, 29), LocalDate.of(2028, 2, 1), LocalDate.of(2028, 3, 1)));
        assertEquals(d("11.26"), InvoiceMath.prorate(d("349"), LocalDate.of(2027, 3, 31), mar, LocalDate.of(2027, 4, 1)));
        assertEquals(d("0.00"), InvoiceMath.prorate(d("349"), mar, feb, mar));
    }

    @Test @DisplayName("Each line is rounded half up; VAT is worked out once, on the total")
    void rounding() {
        assertEquals(d("0.13"), InvoiceMath.cents(d("0.125")));
        Company c = new Company().flat("a", "299").flat("b", "499").flat("c", "599");
        assertEquals(List.of(d("284.05"), d("474.05"), d("569.05")), c.lines(JAN).stream().map(BillingLine::net).toList());
        assertEquals(new InvoiceMath.Totals(d("1327.15"), d("199.07"), d("1526.22")), c.total(JAN));
        for (BillingLine l : c.lines(JAN)) assertEquals(l.gross(), l.net().add(l.discountAmount()));
    }

    // ── Discounts ────────────────────────────────────────────────────────────────

    @Test @DisplayName("The ladder starts at 3, 5, 8 and 12 modules that are paid for")
    void ladder() {
        Integer[] pct = {0, 0, 5, 5, 10, 10, 10, 15, 15, 15, 15, 20, 20};
        for (int n = 1; n <= 13; n++) {
            Discount b = LADDER.best("x", n, null);
            assertEquals(pct[n - 1], b == null ? 0 : b.pct().intValue());
        }
    }

    @Test @DisplayName("Trials, free modules and R0 modules do not count towards the ladder")
    void whatCounts() {
        Company c = new Company().flat("a", "100").flat("b", "100").flat("zero", "0");
        c.modules.add(new Held("t", "t", d("100"), true, null, true, null));
        c.modules.add(new Held("invoicing", "Invoicing", d("199"), false, null, false, null));
        assertEquals(2, InvoiceLines.pricedModules(c.state()));
        assertEquals(d("200.00"), c.total(JAN).exVat());
        assertEquals(1L, c.lines(JAN).stream().filter(l -> l.kind() == Kind.TRIAL).count());
    }

    @Test @DisplayName("Each module gets its own best discount and never two; it names its source")
    void bestSingle() {
        Company c = new Company().flat("a", "100").flat("b", "100").flat("d", "100");
        c.discounts = new Discounts(LADDER.ladder(), List.of(new Partner("Acme", d("12.50"), "b")));
        c.modules.set(0, new Held("a", "a", d("100"), false, null, true, new Discount(d("20"), "CODE:WELCOME")));
        assertEquals(List.of("CODE:WELCOME", "PARTNERSHIP:Acme", "VOLUME:3 modules"), c.lines(JAN).stream().map(BillingLine::discountSource).toList());
        assertEquals(d("262.50"), c.total(JAN).exVat());
    }

    @Test @DisplayName("A volume discount fixed long ago is not used; the ladder of today is")
    void volumeIsLive() {
        assertNull(LADDER.best("a", 2, new Discount(d("15"), "VOLUME:8 modules")));
        assertEquals("CODE:X", LADDER.best("a", 5, new Discount(d("10"), "CODE:X")).source());
    }

    // ── One-off lines and years ──────────────────────────────────────────────────

    @Test @DisplayName("A module that started during the month is charged by the day, once, and in full from the next month")
    void startedDuringTheMonth() {
        Company c = new Company();
        LocalDate day = LocalDate.of(2027, 1, 20);
        c.modules.add(new Held("fuel", "Fuel", d("350"), false, day, true, null));
        c.started.add(new Started(UUID.randomUUID(), "fuel", "Fuel", null, null, d("350.00"), day, JAN.atDay(1), LocalDate.of(2027, 2, 1), null));
        assertEquals(List.of(d("135.48")), c.lines(JAN).stream().map(BillingLine::net).toList());
        assertEquals(List.of(d("350.00"), d("135.48")), c.lines(JAN.plusMonths(1)).stream().map(BillingLine::net).toList());
        c.started.clear();
        assertEquals(List.of(d("350.00")), c.lines(JAN.plusMonths(1)).stream().map(BillingLine::net).toList());
    }

    @Test @DisplayName("A yearly price is charged in the month its year begins and not in between")
    void yearly() {
        Company c = new Company();
        c.terms.put("platform", terms("platform", "GROWTH", "12990", true, "2027-01-01"));
        assertEquals(d("12990.00"), c.total(JAN).exVat());
        assertEquals(d("0.00"), c.total(YearMonth.of(2027, 2)).exVat());
        // Began on the 20th: charged that day (owed), not again on the month's invoice; the second year is on the invoice.
        Terms t = terms("platform", "GROWTH", "12990", true, "2027-01-20");
        c.terms.put("platform", t);
        assertEquals(d("0.00"), c.total(JAN).exVat());
        c.terms.put("platform", new Terms(t.subscriptionId(), "platform", "GROWTH", "Growth", true, t.amount(), null, null, null, null, LocalDate.of(2028, 1, 20), LocalDate.of(2029, 1, 20), false));
        assertEquals(d("12990.00"), c.total(YearMonth.of(2028, 1)).exVat());
    }

    @Test @DisplayName("An upgrade difference that begins next month waits for that month's invoice")
    void futureDeltaWaits() {
        Company c = new Company().platform("GROWTH", "1299");
        c.deltas.add(new TierDelta(UUID.randomUUID(), "platform", "Growth", d("500"), LocalDate.of(2027, 2, 10), LocalDate.of(2027, 2, 1), LocalDate.of(2027, 3, 1)));
        assertEquals(1, c.lines(JAN).size());
        assertEquals(2, c.lines(YearMonth.of(2027, 2)).size());
    }
}
