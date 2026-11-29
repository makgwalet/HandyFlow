package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * A credit note reverses what was actually posted when its invoice was issued, not what the invoice says now (repairs,
 * re-rating and account changes can make the two differ). A credit for the whole invoice mirrors the issue journal exactly;
 * a part credit shares the revenue over the accounts the invoice was posted to in the same proportions, and takes the VAT from
 * the posted VAT account. If the original journal cannot be read as an invoice posting, nothing is guessed: the result is a
 * problem, and the credit note goes to Posting problems until the invoice is repaired. Pure.
 */
public final class CreditMirrorRules {
    private CreditMirrorRules() {}

    /** One line of the journal the invoice was posted with. */
    public record Posted(UUID accountId, BigDecimal debit, BigDecimal credit) {}

    /** One line to post. Exactly one of debit and credit is set. */
    public record Out(UUID accountId, BigDecimal debit, BigDecimal credit, Kind kind) {}

    public enum Kind { REVENUE, VAT, RECEIVABLE }

    /** The lines to post, or why they cannot be worked out. */
    public record Result(List<Out> lines, String problem) {
        public boolean ok() { return problem == null; }
    }

    private static BigDecimal nz(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    private static Result fail(String why) { return new Result(List.of(), why); }

    /**
     * @param original     the lines of the invoice's issue journal
     * @param vatAccountId the VAT output account (where the issue journal's VAT credit was posted), or null when the company has none
     * @param subtotal     the credit's amount excluding VAT
     * @param vat          the credit's VAT
     * @param total        the credit's total
     */
    public static Result mirror(List<Posted> original, UUID vatAccountId, BigDecimal subtotal, BigDecimal vat, BigDecimal total) {
        if (original == null || original.isEmpty()) return fail("The invoice has no posting to reverse");
        BigDecimal sub = nz(subtotal), tax = nz(vat), tot = nz(total);
        if (sub.add(tax).compareTo(tot) != 0) return fail("The credit note's subtotal and VAT do not add up to its total");

        BigDecimal receivable = BigDecimal.ZERO, vatPosted = BigDecimal.ZERO;
        UUID receivableAccount = null;
        Map<UUID, BigDecimal> revenue = new LinkedHashMap<>();
        for (Posted p : original) {
            if (nz(p.debit()).signum() > 0 && nz(p.credit()).signum() > 0) return fail("A line of the invoice's posting is both a debit and a credit");
            if (nz(p.debit()).signum() > 0) {
                if (receivableAccount != null && !receivableAccount.equals(p.accountId())) return fail("The invoice's posting debits more than one account");
                receivableAccount = p.accountId();
                receivable = receivable.add(p.debit());
            } else if (nz(p.credit()).signum() > 0) {
                if (vatAccountId != null && vatAccountId.equals(p.accountId())) vatPosted = vatPosted.add(p.credit());
                else revenue.merge(p.accountId(), p.credit(), BigDecimal::add);
            }
        }
        BigDecimal revenuePosted = revenue.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (receivableAccount == null || receivable.signum() <= 0) return fail("The invoice's posting has no receivable debit");
        if (revenuePosted.add(vatPosted).compareTo(receivable) != 0) return fail("The invoice's posting does not balance, or its VAT line cannot be identified");

        boolean whole = sub.compareTo(revenuePosted) == 0 && tax.compareTo(vatPosted) == 0 && tot.compareTo(receivable) == 0;
        List<Out> out = new ArrayList<>();
        if (whole) {
            revenue.forEach((account, amount) -> out.add(new Out(account, amount, null, Kind.REVENUE)));
            if (vatPosted.signum() > 0) out.add(new Out(vatAccountId, vatPosted, null, Kind.VAT));
            out.add(new Out(receivableAccount, null, receivable, Kind.RECEIVABLE));
            return new Result(out, null);
        }

        if (sub.compareTo(revenuePosted) > 0) return fail("The credit is more than the revenue the invoice was posted with");
        if (tax.compareTo(vatPosted) > 0) return fail(vatPosted.signum() == 0 ? "The invoice was posted without VAT, so a credit cannot carry VAT"
                : "The credit's VAT is more than the VAT the invoice was posted with");
        Map<String, BigDecimal> basis = new LinkedHashMap<>();
        revenue.forEach((account, amount) -> basis.put(account.toString(), amount));
        Map<String, BigDecimal> shared = RevenueRules.apportion(sub, basis);
        BigDecimal given = shared.values().stream().reduce(BigDecimal.ZERO, BigDecimal::add);
        if (given.compareTo(sub) != 0) return fail("The credit could not be shared over the accounts the invoice was posted to");
        shared.forEach((account, amount) -> out.add(new Out(UUID.fromString(account), amount, null, Kind.REVENUE)));
        if (tax.signum() > 0) out.add(new Out(vatAccountId, tax, null, Kind.VAT));
        out.add(new Out(receivableAccount, null, tot, Kind.RECEIVABLE));
        return new Result(out, null);
    }
}
