package za.co.handyflow.platform.clinic.application.internal;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Where money handed back comes from (patch 1005). Money the payment still has on account goes first, because it was not paying any
 * visit; after that the newest visit's share is taken first, then the next newest. Each part taken off a visit puts that visit's
 * balance back up. Pure.
 */
final class RefundSplitRules {

    private RefundSplitRules() {}

    /** What a visit still holds of one payment: what was linked to it, less what earlier refunds already took off it. */
    record Held(UUID claimId, Instant createdAt, BigDecimal held) {}

    /** A part of a refund. An empty claim means money that was on account. */
    record Part(UUID claimId, BigDecimal amount) {}

    private static BigDecimal z(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    /** What a visit holds after earlier refunds took parts off it; never below nothing. */
    static BigDecimal remaining(BigDecimal linked, BigDecimal alreadyTaken) { return z(linked).subtract(z(alreadyTaken)).max(BigDecimal.ZERO); }

    /** What of the payment is neither linked to a visit nor already handed back from on-account money. */
    static BigDecimal onAccount(BigDecimal paymentAmount, BigDecimal linkedTotal, BigDecimal onAccountTaken) {
        return z(paymentAmount).subtract(z(linkedTotal)).subtract(z(onAccountTaken)).max(BigDecimal.ZERO);
    }

    /**
     * The parts of a refund. They always add up to the refund: should the visits and the account together hold less than the amount
     * (they cannot, if the amount was checked first), the rest is shown as taken from money on account rather than lost.
     */
    static List<Part> split(BigDecimal amount, BigDecimal onAccount, List<Held> held) {
        BigDecimal left = z(amount);
        List<Part> parts = new ArrayList<>();
        BigDecimal fromAccount = left.min(z(onAccount)).max(BigDecimal.ZERO);
        left = left.subtract(fromAccount);
        List<Held> newestFirst = held.stream().filter(h -> z(h.held()).signum() > 0)
                .sorted(Comparator.comparing(Held::createdAt, Comparator.nullsFirst(Comparator.<Instant>naturalOrder())).reversed()
                        .thenComparing(Held::claimId, Comparator.reverseOrder())).toList();
        List<Part> fromVisits = new ArrayList<>();
        for (Held h : newestFirst) {
            if (left.signum() <= 0) break;
            BigDecimal take = left.min(h.held());
            fromVisits.add(new Part(h.claimId(), take));
            left = left.subtract(take);
        }
        BigDecimal account = fromAccount.add(left.max(BigDecimal.ZERO));
        if (account.signum() > 0) parts.add(new Part(null, account));
        parts.addAll(fromVisits);
        return parts;
    }

    /** What the parts take off visits (money on account is not counted). */
    static BigDecimal offVisits(List<Part> parts) {
        return parts.stream().filter(p -> p.claimId() != null).map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }

    /** What all the parts add up to (money on account and money off visits). */
    static BigDecimal total(List<Part> parts) {
        return parts.stream().map(Part::amount).reduce(BigDecimal.ZERO, BigDecimal::add);
    }
}
