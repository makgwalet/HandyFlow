package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/**
 * POS-9: which cashiers stand out. Pure. A flag is a reason to look, never proof: it compares a person with the whole business and only
 * speaks once there is enough activity to mean something. The numbers are starting points; the report says so.
 */
final class PosFraudRules {
    private PosFraudRules() {}

    record Row(String key, String name, int sales, BigDecimal salesTotal, BigDecimal discountTotal,
               int refunds, BigDecimal refundsTotal, int voids, BigDecimal voidsTotal,
               int paidOuts, BigDecimal paidOutsTotal, int shortShifts, BigDecimal shortTotal) {}

    static final BigDecimal MIN_SALES_VALUE = new BigDecimal("1000");
    static final BigDecimal REFUND_RATE = new BigDecimal("0.05");
    static final BigDecimal VOID_RATE = new BigDecimal("0.03");
    static final BigDecimal DISCOUNT_RATE = new BigDecimal("0.10");
    static final BigDecimal PAID_OUT_TOTAL = new BigDecimal("500");
    static final int MIN_VOIDS = 3, MIN_REFUNDS = 3, MIN_PAID_OUTS = 3, MIN_SHORT_SHIFTS = 2;

    static BigDecimal rate(BigDecimal part, BigDecimal whole) {
        if (part == null || whole == null || whole.signum() <= 0) return BigDecimal.ZERO;
        return part.divide(whole, 4, RoundingMode.HALF_UP);
    }

    private static String pct(BigDecimal r) { return r.multiply(new BigDecimal("100")).setScale(1, RoundingMode.HALF_UP) + "%"; }

    /** The business as a whole, for comparison. */
    static Row total(List<Row> rows) {
        int s = 0, rf = 0, v = 0, p = 0, sh = 0;
        BigDecimal st = BigDecimal.ZERO, dt = BigDecimal.ZERO, rt = BigDecimal.ZERO, vt = BigDecimal.ZERO, pt = BigDecimal.ZERO, sht = BigDecimal.ZERO;
        for (Row r : rows) {
            s += r.sales(); rf += r.refunds(); v += r.voids(); p += r.paidOuts(); sh += r.shortShifts();
            st = st.add(r.salesTotal()); dt = dt.add(r.discountTotal()); rt = rt.add(r.refundsTotal()); vt = vt.add(r.voidsTotal());
            pt = pt.add(r.paidOutsTotal()); sht = sht.add(r.shortTotal());
        }
        return new Row("*", "Everyone", s, st, dt, rf, rt, v, vt, p, pt, sh, sht);
    }

    /** Plain-words reasons this person is worth a look; empty when nothing stands out. */
    static List<String> flags(Row r, Row everyone) {
        // Compared with everyone ELSE, so a heavy offender cannot hide by lifting the average.
        Row all = new Row("*", "Others", 0, everyone.salesTotal().subtract(r.salesTotal()), everyone.discountTotal().subtract(r.discountTotal()),
                0, everyone.refundsTotal().subtract(r.refundsTotal()), 0, everyone.voidsTotal().subtract(r.voidsTotal()), 0, BigDecimal.ZERO, 0, BigDecimal.ZERO);
        List<String> out = new ArrayList<>();
        boolean enough = r.salesTotal().compareTo(MIN_SALES_VALUE) >= 0;
        BigDecimal refundRate = rate(r.refundsTotal(), r.salesTotal()), allRefund = rate(all.refundsTotal(), all.salesTotal());
        if (enough && r.refunds() >= MIN_REFUNDS && refundRate.compareTo(REFUND_RATE) >= 0 && refundRate.compareTo(allRefund.multiply(new BigDecimal("2"))) >= 0) {
            out.add("Refunds are " + pct(refundRate) + " of their sales (everyone else: " + pct(allRefund) + ")");
        }
        BigDecimal voidRate = rate(r.voidsTotal(), r.salesTotal()), allVoid = rate(all.voidsTotal(), all.salesTotal());
        if (enough && r.voids() >= MIN_VOIDS && voidRate.compareTo(VOID_RATE) >= 0 && voidRate.compareTo(allVoid.multiply(new BigDecimal("2"))) >= 0) {
            out.add("Voided sales are " + pct(voidRate) + " of their sales (everyone else: " + pct(allVoid) + ")");
        }
        BigDecimal listed = r.salesTotal().add(r.discountTotal());
        BigDecimal discRate = rate(r.discountTotal(), listed), allDisc = rate(all.discountTotal(), all.salesTotal().add(all.discountTotal()));
        if (enough && discRate.compareTo(DISCOUNT_RATE) >= 0 && discRate.compareTo(allDisc.multiply(new BigDecimal("2"))) >= 0) {
            out.add("Discounts are " + pct(discRate) + " of the listed price (everyone else: " + pct(allDisc) + ")");
        }
        if (r.paidOuts() >= MIN_PAID_OUTS && r.paidOutsTotal().compareTo(PAID_OUT_TOTAL) >= 0) {
            out.add(r.paidOuts() + " cash paid-outs from the drawer");
        }
        if (r.shortShifts() >= MIN_SHORT_SHIFTS) {
            out.add(r.shortShifts() + " shifts closed short");
        }
        return out;
    }
}
