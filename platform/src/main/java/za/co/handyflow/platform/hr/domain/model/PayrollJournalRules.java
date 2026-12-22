package za.co.handyflow.platform.hr.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The journal for one finalised pay run. Pure.
 * <p>
 * Debits: pay and allowances earned (the salaries line), and the employer's UIF and SDL (the employer cost line). Credits: PAYE (with any tax
 * directed on severance, less ETI), UIF (employee and employer share), SDL, ETI relief, other deductions (medical aid, pension, recoveries and
 * the like, owed to someone else) and net pay. It balances because net pay is what is left of earnings after the deductions. Non-cash taxable
 * benefits are not in the journal. Which account each line goes to is the company's choice; nothing here knows account numbers.
 */
public final class PayrollJournalRules {

    private PayrollJournalRules() {}

    private static final BigDecimal TOLERANCE = new BigDecimal("0.01");

    /** The sums over a run's payslips. */
    public record Totals(BigDecimal earnings, BigDecimal paye, BigDecimal severanceTax, BigDecimal uifEmployee, BigDecimal uifEmployer,
                         BigDecimal sdl, BigDecimal medicalAid, BigDecimal pension, BigDecimal otherDeductions, BigDecimal netPay, BigDecimal eti) {}

    /** The account codes the company chose. A null or blank code means not chosen. */
    public record Codes(String salaries, String employerCost, String paye, String uif, String sdl, String netPay, String deductions, String eti) {
        public static final Codes NONE = new Codes(null, null, null, null, null, null, null, null);
    }

    public record Line(String key, String label, String accountCode, BigDecimal debit, BigDecimal credit) {}

    /** Lines to post, or a problem in plain words (never both). */
    public record Plan(List<Line> lines, String problem, BigDecimal total) {
        public boolean ok() { return problem == null; }
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }
    private static boolean has(String c) { return c != null && !c.isBlank(); }

    /** The accounts of a code that is allowed: short, no spaces. */
    public static String codeProblem(String code) {
        if (code == null || code.isBlank()) return null;
        String c = code.trim();
        return c.length() > 20 || c.contains(" ") ? "An account code is at most 20 characters with no spaces." : null;
    }

    public static String reasonProblem(String reason) {
        return reason == null || reason.trim().length() < 5 ? "Give a reason for the change, so it can be explained later." : null;
    }

    /**
     * A cost centre that has its own accounts, with what its people cost in this run. Blank codes fall back to the company's. Only mapped cost centres
     * are listed; everyone else stays in the company's lines.
     */
    public record Centre(String code, String salariesCode, String employerCostCode, BigDecimal earnings, BigDecimal employerCost) {}

    public static Plan plan(Totals t, Codes c, java.util.function.Predicate<String> accountExists) {
        return plan(t, c, accountExists, List.of());
    }

    public static Plan plan(Totals t, Codes c, java.util.function.Predicate<String> accountExists, List<Centre> centres) {
        BigDecimal earnings = nz(t.earnings()), paye = nz(t.paye()).add(nz(t.severanceTax())), eti = nz(t.eti());
        BigDecimal uifEe = nz(t.uifEmployee()), uifEr = nz(t.uifEmployer()), sdl = nz(t.sdl());
        BigDecimal other = nz(t.medicalAid()).add(nz(t.pension())).add(nz(t.otherDeductions()));
        BigDecimal net = nz(t.netPay());

        if (earnings.signum() <= 0) return fail("The pay run has no earnings to post.");
        // Net pay must be what is left of earnings after the deductions, or the payslips do not add up and nothing is posted.
        BigDecimal expectedNet = earnings.subtract(paye).subtract(uifEe).subtract(other);
        if (expectedNet.subtract(net).abs().compareTo(TOLERANCE) > 0)
            return fail("Net pay does not equal earnings less deductions on the payslips, so the journal would not balance. Check the pay run.");
        if (eti.signum() < 0 || net.signum() < 0) return fail("The pay run has a negative net pay or ETI, so it cannot be posted automatically.");
        if (eti.compareTo(paye) > 0) return fail("ETI is more than the PAYE of this run (the rest carries forward on the return), so post this run by hand.");

        List<Line> lines = new ArrayList<>();
        List<String> missing = new ArrayList<>();
        BigDecimal centreEarnings = BigDecimal.ZERO, centreEmployer = BigDecimal.ZERO;
        for (Centre ce : centres == null ? List.<Centre>of() : centres) {
            BigDecimal e = nz(ce.earnings()), er = nz(ce.employerCost());
            centreEarnings = centreEarnings.add(e);
            centreEmployer = centreEmployer.add(er);
            add(lines, missing, has(ce.salariesCode()) ? ce.salariesCode() : c.salaries(), "salaries:" + ce.code(), "Salaries and wages (" + ce.code() + ")", e, null);
            add(lines, missing, has(ce.employerCostCode()) ? ce.employerCostCode() : c.employerCost(), "employer-cost:" + ce.code(), "Employer UIF and SDL (" + ce.code() + ")", er, null);
        }
        // The cost centres can never be given more than the run holds; whatever they do not take stays on the company's own lines.
        if (centreEarnings.subtract(earnings).compareTo(TOLERANCE) > 0 || centreEmployer.subtract(uifEr.add(sdl)).compareTo(TOLERANCE) > 0)
            return fail("The cost centre amounts are more than the pay run holds, so the journal would not balance. Check the pay run.");
        add(lines, missing, c.salaries(), "salaries", "Salaries and wages", rest(earnings, centreEarnings), null);
        add(lines, missing, c.employerCost(), "employer-cost", "Employer UIF and SDL", rest(uifEr.add(sdl), centreEmployer), null);
        add(lines, missing, c.paye(), "paye", "PAYE payable", null, paye.subtract(eti));
        add(lines, missing, c.uif(), "uif", "UIF payable", null, uifEe.add(uifEr));
        add(lines, missing, c.sdl(), "sdl", "SDL payable", null, sdl);
        add(lines, missing, c.eti(), "eti", "ETI relief", null, eti);
        add(lines, missing, c.deductions(), "deductions", "Deductions payable to others", null, other);
        add(lines, missing, c.netPay(), "net-pay", "Net pay owed to employees", null, net);
        if (!missing.isEmpty()) return fail("Choose an account for: " + String.join(", ", missing) + ".");
        for (Line l : lines)
            if (accountExists != null && !accountExists.test(l.accountCode()))
                return fail("Account " + l.accountCode() + " (" + l.label() + ") is not in the chart of accounts.");

        BigDecimal dr = lines.stream().map(Line::debit).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = lines.stream().map(Line::credit).reduce(BigDecimal.ZERO, BigDecimal::add);
        if (dr.subtract(cr).abs().compareTo(TOLERANCE) > 0) return fail("The journal does not balance (debits " + dr + ", credits " + cr + ").");
        return new Plan(lines, null, dr);
    }

    /** A line that has an amount needs an account; a line with no amount is left out whatever its account. */
    private static void add(List<Line> lines, List<String> missing, String code, String key, String label, BigDecimal debit, BigDecimal credit) {
        BigDecimal amount = debit != null ? debit : credit;
        if (amount == null || amount.signum() == 0) return;
        if (!has(code)) { missing.add(label); return; }
        lines.add(new Line(key, label, code.trim(), debit == null ? BigDecimal.ZERO : debit, credit == null ? BigDecimal.ZERO : credit));
    }

    /** What is left after the cost centres; a rounding difference inside the tolerance is not a negative line. */
    private static BigDecimal rest(BigDecimal whole, BigDecimal taken) {
        BigDecimal r = whole.subtract(taken);
        return r.signum() < 0 ? BigDecimal.ZERO : r;
    }

    private static Plan fail(String why) { return new Plan(List.of(), why, BigDecimal.ZERO); }
}
