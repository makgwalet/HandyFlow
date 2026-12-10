package za.co.handyflow.platform.auditpractice.application.internal;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** Rules for the misstatement register and its summary. Pure, so tested without Spring or a database. The summary sets figures beside the materiality the firm approved; it does not conclude anything. */
public final class MisstatementRules {

    private MisstatementRules() {}

    public record Item(String status, BigDecimal profit, BigDecimal netAssets) {}
    public record Mat(BigDecimal overall, BigDecimal performance, BigDecimal trivial) {}
    public record Level(String name, BigDecimal amount, boolean atOrAbove) {}
    public record Summary(int identified, int adjusted, int unadjusted, int belowTrivial,
                          BigDecimal unadjustedProfitNet, BigDecimal unadjustedProfitGross, BigDecimal unadjustedNetAssetsNet, BigDecimal unadjustedNetAssetsGross,
                          BigDecimal unadjustedAggregate, List<Level> against) {}

    public static String bodyProblem(String description, String kind, BigDecimal profit, BigDecimal netAssets) {
        if (description == null || description.isBlank()) return "Describe the misstatement";
        if (description.length() > 5000) return "The description is too long (5 000 characters at most)";
        if (!"FACTUAL".equals(kind) && !"JUDGMENTAL".equals(kind) && !"PROJECTED".equals(kind)) return "Choose factual, judgmental or projected";
        if (profit == null && netAssets == null) return "Enter the effect on profit, on net assets, or both";
        return null;
    }

    public static String editProblem(String status) {
        return "IDENTIFIED".equals(status) ? null : "Reopen the misstatement before changing it";
    }

    /** Resolving needs management's response. */
    public static String resolveProblem(String currentStatus, String target, String response) {
        if (!"IDENTIFIED".equals(currentStatus)) return "That misstatement is already resolved; reopen it first";
        if (!"ADJUSTED".equals(target) && !"UNADJUSTED".equals(target)) return "Choose corrected or left uncorrected";
        if (response == null || response.isBlank()) return "Record management's response";
        if (response.length() > 5000) return "The response is too long (5 000 characters at most)";
        return null;
    }

    public static String reopenProblem(String currentStatus, String reason) {
        if ("IDENTIFIED".equals(currentStatus)) return "That misstatement is not resolved";
        if (reason == null || reason.isBlank()) return "Say why it is being reopened";
        return null;
    }

    private static BigDecimal nz(BigDecimal b) { return b == null ? BigDecimal.ZERO : b; }

    /** The largest single effect of an item, ignoring sign. */
    public static BigDecimal magnitude(Item i) { return nz(i.profit()).abs().max(nz(i.netAssets()).abs()); }

    /**
     * Totals of what was left uncorrected, set against the approved materiality figures. Sums are of signed effects (net) and of absolute effects (gross); the aggregate
     * compared with materiality is the larger of the two gross sums. "Below trivial" counts items whose own largest effect is under the clearly-trivial figure.
     */
    public static Summary summarise(List<Item> items, Mat m) {
        int id = 0, adj = 0, un = 0, trivial = 0;
        BigDecimal pn = BigDecimal.ZERO, pg = BigDecimal.ZERO, an = BigDecimal.ZERO, ag = BigDecimal.ZERO;
        for (Item i : items) {
            switch (i.status()) {
                case "IDENTIFIED" -> id++;
                case "ADJUSTED" -> adj++;
                default -> {
                    un++;
                    pn = pn.add(nz(i.profit())); pg = pg.add(nz(i.profit()).abs());
                    an = an.add(nz(i.netAssets())); ag = ag.add(nz(i.netAssets()).abs());
                }
            }
            if (m != null && magnitude(i).compareTo(m.trivial()) < 0) trivial++;
        }
        BigDecimal aggregate = pg.max(ag);
        List<Level> against = new ArrayList<>();
        if (m != null) {
            against.add(new Level("Overall materiality", m.overall(), aggregate.compareTo(m.overall()) >= 0));
            against.add(new Level("Performance materiality", m.performance(), aggregate.compareTo(m.performance()) >= 0));
            against.add(new Level("Clearly trivial", m.trivial(), aggregate.compareTo(m.trivial()) >= 0));
        }
        return new Summary(id, adj, un, trivial, pn, pg, an, ag, aggregate, against);
    }
}
