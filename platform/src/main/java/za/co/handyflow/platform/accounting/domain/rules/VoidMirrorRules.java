package za.co.handyflow.platform.accounting.domain.rules;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/** The journal that undoes a voided invoice's issue journal: every line with its debit and credit swapped. Pure. */
public final class VoidMirrorRules {

    private VoidMirrorRules() {}

    public record Posted(UUID accountId, BigDecimal debit, BigDecimal credit) {}

    public record Result(List<Posted> lines, String problem) {
        public boolean ok() { return problem == null; }
    }

    public static Result mirror(List<Posted> original) {
        if (original == null || original.isEmpty()) return new Result(List.of(), "The invoice's posting has no lines to reverse.");
        BigDecimal debits = BigDecimal.ZERO, credits = BigDecimal.ZERO;
        List<Posted> out = new ArrayList<>();
        for (Posted p : original) {
            BigDecimal d = p.debit() == null ? BigDecimal.ZERO : p.debit();
            BigDecimal c = p.credit() == null ? BigDecimal.ZERO : p.credit();
            debits = debits.add(d);
            credits = credits.add(c);
            out.add(new Posted(p.accountId(), c.signum() > 0 ? c : null, d.signum() > 0 ? d : null));
        }
        if (debits.compareTo(credits) != 0)
            return new Result(List.of(), "The invoice's posting does not balance (debits " + debits.toPlainString() + ", credits " + credits.toPlainString() + "), so it cannot be mirrored.");
        return new Result(out, null);
    }
}
