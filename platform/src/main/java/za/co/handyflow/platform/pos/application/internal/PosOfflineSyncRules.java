package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * What becomes of one uploaded offline sale (O4), with no database or framework. The order matters:
 * the device and the sale's own id come first, then what is never allowed offline (refused), then what needs a person to look (an exception).
 * Nothing here turns a shortage into a refusal: a sale that already happened is never lost, it is held for a manager.
 */
final class PosOfflineSyncRules {

    enum Outcome { ACCEPTED, DUPLICATE, EXCEPTION, REJECTED }

    record Verdict(Outcome outcome, String reason) {
        static Verdict of(Outcome o, String reason) { return new Verdict(o, reason); }
    }

    /** One line as uploaded, with what the server has for the item now (null when it cannot be sold any more). */
    record Line(UUID catalogueItemId, BigDecimal qty, BigDecimal unitPrice, BigDecimal discountPct, BigDecimal currentPrice, boolean sellableNow) {}

    record Facts(boolean offlineReady, boolean deviceKnown, boolean deviceRevoked, boolean alreadySeen,
                 String clientTransactionId, String paymentMethod, boolean hasCustomer, boolean hasSplit,
                 List<Line> lines, BigDecimal maxSaleValue, BigDecimal priceTolerancePct, Integer maxClockSkewMinutes,
                 Instant soldAt, Instant receivedAt, boolean shiftMismatch) {}

    private PosOfflineSyncRules() {}

    static Verdict judge(Facts f) {
        if (!f.offlineReady()) return Verdict.of(Outcome.REJECTED, "Offline selling is not switched on for this business.");
        if (!f.deviceKnown()) return Verdict.of(Outcome.REJECTED, "This till is not registered for offline selling.");
        if (f.deviceRevoked()) return Verdict.of(Outcome.REJECTED, "This till has been revoked.");

        String idProblem = PosSaleRules.clientTransactionIdProblem(f.clientTransactionId());
        if (f.clientTransactionId() == null || f.clientTransactionId().isBlank()) return Verdict.of(Outcome.REJECTED, "The sale has no id of its own.");
        if (idProblem != null) return Verdict.of(Outcome.REJECTED, idProblem);
        if (f.alreadySeen()) return Verdict.of(Outcome.DUPLICATE, "This sale was already received.");

        String malformed = malformed(f.lines());
        if (malformed != null) return Verdict.of(Outcome.REJECTED, malformed);
        if (!"CASH".equals(f.paymentMethod())) return Verdict.of(Outcome.REJECTED, "Only cash sales can be made offline.");
        if (f.hasSplit()) return Verdict.of(Outcome.REJECTED, "A split payment cannot be made offline.");
        if (f.hasCustomer()) return Verdict.of(Outcome.REJECTED, "A sale to a customer or on account cannot be made offline.");

        List<String> why = new ArrayList<>();
        if (f.shiftMismatch()) why.add("The shift this sale was made in is closed or is not the open one.");
        if (f.lines().stream().anyMatch(l -> l.discountPct() != null && l.discountPct().signum() > 0)) why.add("A discount was given offline.");
        for (Line l : f.lines()) {
            if (!l.sellableNow()) { why.add("An item is no longer for sale."); break; }
        }
        if (f.priceTolerancePct() != null) {
            for (Line l : f.lines()) {
                if (l.sellableNow() && priceDiffers(l.unitPrice(), l.currentPrice(), f.priceTolerancePct())) { why.add("A price differs from today's price by more than the owner allows."); break; }
            }
        }
        if (f.maxSaleValue() != null && total(f.lines()).compareTo(f.maxSaleValue()) > 0) why.add("The sale is worth more than the owner allows for one offline sale.");
        if (f.maxClockSkewMinutes() != null && f.soldAt() != null && f.receivedAt() != null
                && f.soldAt().isAfter(f.receivedAt().plus(Duration.ofMinutes(f.maxClockSkewMinutes())))) {
            why.add("The till's clock was ahead of the server's by more than the owner allows.");
        }
        if (!why.isEmpty()) return Verdict.of(Outcome.EXCEPTION, String.join(" ", why));
        return Verdict.of(Outcome.ACCEPTED, null);
    }

    /** A sale that cannot be a real one: no lines, or a line with no quantity or price. */
    static String malformed(List<Line> lines) {
        if (lines == null || lines.isEmpty()) return "The sale has no items.";
        for (Line l : lines) {
            if (l.qty() == null || l.qty().signum() <= 0) return "An item has no quantity.";
            if (l.unitPrice() == null || l.unitPrice().signum() < 0) return "An item has no price.";
            if (l.discountPct() != null && (l.discountPct().signum() < 0 || l.discountPct().compareTo(BigDecimal.valueOf(100)) > 0)) return "An item's discount is not valid.";
        }
        return null;
    }

    /** What the sale is worth before VAT is looked at: quantity times price less line discounts, to the cent. */
    static BigDecimal total(List<Line> lines) {
        BigDecimal t = BigDecimal.ZERO;
        for (Line l : lines) {
            BigDecimal gross = l.qty().multiply(l.unitPrice());
            BigDecimal disc = l.discountPct() == null ? BigDecimal.ZERO : gross.multiply(l.discountPct()).divide(BigDecimal.valueOf(100), 2, RoundingMode.HALF_UP);
            t = t.add(gross.subtract(disc));
        }
        return t.setScale(2, RoundingMode.HALF_UP);
    }

    /** True when the sold price is further from today's price than the allowed percentage of today's price. */
    static boolean priceDiffers(BigDecimal sold, BigDecimal current, BigDecimal tolerancePct) {
        if (current == null || current.signum() <= 0) return true;
        BigDecimal diff = sold.subtract(current).abs();
        BigDecimal allowed = current.multiply(tolerancePct).divide(BigDecimal.valueOf(100), 4, RoundingMode.HALF_UP);
        return diff.compareTo(allowed) > 0;
    }
}
