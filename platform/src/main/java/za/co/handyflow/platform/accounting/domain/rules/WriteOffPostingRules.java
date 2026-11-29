package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/**
 * The lines of the three bad-debt journals, as roles (the service turns a role into an account). Amounts are VAT inclusive;
 * the VAT part is what the write-off decided is claimable (zero when there is no relief).
 * <pre>
 *  write-off : Dr Bad Debts (amount - vat)   Dr VAT relief (vat)   Cr Accounts Receivable (amount)
 *  reversal  : the same, the other way round
 *  recovery  : Dr Bank (amount)              Cr Bad Debts Recovered (amount - vat)   Cr VAT relief (vat)
 * </pre>
 */
public final class WriteOffPostingRules {
    private WriteOffPostingRules() {}

    public enum Role { RECEIVABLE, BAD_DEBT, VAT_RELIEF, BANK, RECOVERED }

    public record Line(Role role, BigDecimal debit, BigDecimal credit) {}

    private static BigDecimal z(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    public static List<Line> writeOff(BigDecimal amount, BigDecimal vat) {
        BigDecimal v = z(vat), net = z(amount).subtract(v);
        List<Line> l = new ArrayList<>();
        if (net.signum() > 0) l.add(new Line(Role.BAD_DEBT, net, null));
        if (v.signum() > 0) l.add(new Line(Role.VAT_RELIEF, v, null));
        l.add(new Line(Role.RECEIVABLE, null, z(amount)));
        return l;
    }

    public static List<Line> reversal(BigDecimal amount, BigDecimal vat) {
        return writeOff(amount, vat).stream().map(x -> new Line(x.role(), x.credit(), x.debit())).toList();
    }

    public static List<Line> recovery(BigDecimal amount, BigDecimal vat) {
        BigDecimal v = z(vat), net = z(amount).subtract(v);
        List<Line> l = new ArrayList<>();
        l.add(new Line(Role.BANK, z(amount), null));
        if (net.signum() > 0) l.add(new Line(Role.RECOVERED, null, net));
        if (v.signum() > 0) l.add(new Line(Role.VAT_RELIEF, null, v));
        return l;
    }

    public static boolean balanced(List<Line> lines) {
        BigDecimal d = BigDecimal.ZERO, c = BigDecimal.ZERO;
        for (Line x : lines) { d = d.add(z(x.debit())); c = c.add(z(x.credit())); }
        return d.compareTo(c) == 0;
    }
}
