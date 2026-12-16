package za.co.handyflow.platform.pos.application.internal;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.List;

/** Phase 2F: the plain-language findings on a session's reconciliation. Pure. Says what differs; never decides who is at fault. */
final class PosReconciliationRules {

    private PosReconciliationRules() {}

    private static BigDecimal n(BigDecimal v) { return v == null ? BigDecimal.ZERO : v; }

    static String rand(BigDecimal v) { return "R" + n(v).setScale(2, RoundingMode.HALF_UP).toPlainString(); }

    /** True when a closed session's expected cash, worked out again now, is not what was stored when it was cashed up. */
    static boolean changedSinceClose(boolean closed, BigDecimal storedExpected, BigDecimal expectedNow) {
        return closed && storedExpected != null && expectedNow != null
                && n(storedExpected).compareTo(n(expectedNow)) != 0;
    }

    static List<String> findings(boolean closed, BigDecimal expected, BigDecimal counted, BigDecimal variance,
                                 BigDecimal expectedNow, String journalStatus, String journalError,
                                 boolean recordsKept, long salesWithoutRecords, long salesNotMatchingRecords) {
        List<String> out = new ArrayList<>();
        if (!closed) out.add("This session is still open, so the figures are up to now and may change.");
        if (closed && counted != null && n(variance).compareTo(BigDecimal.ZERO) != 0) {
            out.add("Counted cash was " + rand(counted) + " against " + rand(expected) + " expected, a difference of "
                    + rand(variance) + ".");
        }
        if (changedSinceClose(closed, expected, expectedNow)) {
            out.add("Expected cash worked out again now is " + rand(expectedNow) + ", but it was " + rand(expected)
                    + " when the session was cashed up. A sale or refund has changed since.");
        }
        if ("FAILED".equals(journalStatus)) {
            out.add("The sales were not posted to the ledger" + (journalError == null || journalError.isBlank() ? "." : ": " + journalError));
        }
        if (recordsKept && salesNotMatchingRecords > 0) {
            out.add(salesNotMatchingRecords + (salesNotMatchingRecords == 1 ? " sale has" : " sales have")
                    + " payment records that do not add up to the sale total.");
        }
        if (recordsKept && salesWithoutRecords > 0) {
            out.add(salesWithoutRecords + (salesWithoutRecords == 1 ? " sale has" : " sales have")
                    + " no payment record (for example made before records were switched on).");
        }
        return out;
    }
}
