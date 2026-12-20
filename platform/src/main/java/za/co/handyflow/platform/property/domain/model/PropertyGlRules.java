package za.co.handyflow.platform.property.domain.model;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The journal lines Property posts for a ledger transaction, as pure rules (PR-17). LedgerService posts from these, and the GL audit
 * compares them with what Accounting holds, so the two can never drift apart. "BANK" stands for the bank account's own GL account.
 */
public final class PropertyGlRules {
    private PropertyGlRules() {}

    public static final String BANK = "BANK";

    public record Codes(String ar, String rent, String other, String vat, String deposit) {}
    public record Line(String account, boolean debit, BigDecimal amount) {}

    public static String incomeCode(Codes c, String chargeType) {
        // Turnover rent is rent, so it goes to the rent income account. Operating cost recoveries stay in other income.
        if ("RENT".equals(chargeType) || "TURNOVER".equals(chargeType)) return c.rent();
        if ("DEPOSIT".equals(chargeType)) return c.deposit();
        return c.other();
    }

    /**
     * @param original CHARGE, RECEIPT or CREDIT: the kind of transaction posted, or the kind being reversed
     * @param flip true for a reversal (the original's lines turned round)
     */
    public static List<Line> lines(String original, boolean flip, String chargeType, BigDecimal excl, BigDecimal vat, BigDecimal gross, Codes c) {
        List<Line> out = new ArrayList<>();
        if ("RECEIPT".equals(original)) {
            out.add(new Line(BANK, !flip, gross));
            out.add(new Line(c.ar(), flip, gross));
            return out;
        }
        boolean arDebit = !"CREDIT".equals(original);   // a charge debits receivables; a credit note credits it
        if (flip) arDebit = !arDebit;
        out.add(new Line(c.ar(), arDebit, gross));
        out.add(new Line(incomeCode(c, chargeType), !arDebit, excl));
        if (vat.signum() > 0) out.add(new Line(c.vat(), !arDebit, vat));
        return out;
    }
}
