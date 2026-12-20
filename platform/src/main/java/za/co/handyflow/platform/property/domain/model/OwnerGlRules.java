package za.co.handyflow.platform.property.domain.model;

import za.co.handyflow.platform.property.domain.model.PropertyGlRules.Line;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The journals for an owner statement (PR-20). Pure.
 * <p>
 * Issue: the owner's rent leaves rent income and goes to "owners payable"; commission and its VAT are taken out of owners payable
 * into income; the owner's costs are taken out of owners payable and recovered. Pay: the payout leaves owners payable for the bank.
 * What is left on owners payable is what the agent still holds for the owner (reserve and any carried-forward balance).
 */
public final class OwnerGlRules {
    private OwnerGlRules() {}

    public record Codes(String payable, String commission, String expense, String vat, String reclass) {}

    private static BigDecimal pos(BigDecimal v) { return v == null || v.signum() < 0 ? BigDecimal.ZERO : v; }

    public static List<Line> issueLines(BigDecimal collected, BigDecimal commissionExcl, BigDecimal commissionVat, BigDecimal expenses, Codes c) {
        List<Line> out = new ArrayList<>();
        BigDecimal col = pos(collected), ce = pos(commissionExcl), cv = pos(commissionVat), ex = pos(expenses);
        if (col.signum() > 0) { out.add(new Line(c.reclass(), true, col)); out.add(new Line(c.payable(), false, col)); }
        if (ce.signum() > 0 || cv.signum() > 0) {
            out.add(new Line(c.payable(), true, ce.add(cv)));
            if (ce.signum() > 0) out.add(new Line(c.commission(), false, ce));
            if (cv.signum() > 0) out.add(new Line(c.vat(), false, cv));
        }
        if (ex.signum() > 0) { out.add(new Line(c.payable(), true, ex)); out.add(new Line(c.expense(), false, ex)); }
        return out;
    }

    public static List<Line> paidLines(BigDecimal payout, Codes c) {
        BigDecimal p = pos(payout);
        if (p.signum() == 0) return List.of();
        return List.of(new Line(c.payable(), true, p), new Line(PropertyGlRules.BANK, false, p));
    }

    public static boolean balanced(List<Line> lines) {
        BigDecimal d = BigDecimal.ZERO, k = BigDecimal.ZERO;
        for (Line l : lines) { if (l.debit()) d = d.add(l.amount()); else k = k.add(l.amount()); }
        return d.compareTo(k) == 0;
    }

    /** Null when the accounts are complete enough to post, otherwise what is missing in plain words. */
    public static String problem(Codes c) {
        if (blank(c.payable())) return "Choose the owners payable account.";
        if (blank(c.commission())) return "Choose the commission income account.";
        if (blank(c.expense())) return "Choose the account where costs paid for owners are recovered.";
        if (blank(c.vat())) return "The VAT account is not set in the Property settings.";
        if (blank(c.reclass())) return "The rent income account is not set in the Property settings.";
        return null;
    }

    private static boolean blank(String s) { return s == null || s.isBlank(); }
}
