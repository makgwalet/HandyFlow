package za.co.handyflow.platform.bookkeeping.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** How the report PDF writes numbers and the result word. Kept apart from the PDF code so it can be tested without the PDF library. */
public final class BkReportFormat {
    private BkReportFormat() {}

    /** Money as the screen shows it: two decimals, spaces for thousands, a minus sign for a negative. */
    public static String figure(BigDecimal v) {
        if (v == null) return "0.00";
        BigDecimal r = v.setScale(2, RoundingMode.HALF_UP);
        String s = r.abs().toPlainString();
        int dot = s.indexOf('.');
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < dot; i++) {
            if (i > 0 && (dot - i) % 3 == 0) out.append(' ');
            out.append(s.charAt(i));
        }
        out.append(s.substring(dot));
        return (r.signum() < 0 ? "-" : "") + out;
    }

    public static String resultWord(BigDecimal netProfit) { return netProfit.signum() < 0 ? "Net loss" : "Net profit"; }
}
