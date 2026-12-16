package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosReconciliationRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static List<String> f(boolean closed, String expected, String counted, String variance, String now,
                                  String journal, String err, boolean kept, long without, long mismatch) {
        return PosReconciliationRules.findings(closed, d(expected), counted == null ? null : d(counted), variance == null ? null : d(variance),
                d(now), journal, err, kept, without, mismatch);
    }

    @Test void aCleanClosedSessionHasNoFindings() {
        assertThat(f(true, "500.00", "500.00", "0.00", "500.00", "POSTED", null, true, 0, 0)).isEmpty();
    }

    @Test void aCashDifferenceIsStatedWithBothFigures() {
        assertThat(f(true, "500.00", "480.50", "-19.50", "500", "POSTED", null, false, 0, 0))
                .containsExactly("Counted cash was R480.50 against R500.00 expected, a difference of R-19.50.");
    }

    @Test void anOpenSessionSaysTheFiguresMayChange() {
        assertThat(PosReconciliationRules.findings(false, d("1"), null, null, d("1"), null, null, false, 0, 0).get(0))
                .startsWith("This session is still open");
    }

    @Test void expectedCashThatMovedAfterCashUpIsFlagged() {
        assertThat(PosReconciliationRules.changedSinceClose(true, d("500.00"), d("485.00"))).isTrue();
        assertThat(PosReconciliationRules.changedSinceClose(true, d("500.0"), d("500.00"))).isFalse();
        assertThat(PosReconciliationRules.changedSinceClose(false, d("1"), d("2"))).isFalse();
        assertThat(PosReconciliationRules.changedSinceClose(true, null, d("2"))).isFalse();
        assertThat(f(true, "500.00", "500.00", "0.00", "485.00", "POSTED", null, false, 0, 0)).hasSize(1);
    }

    @Test void aFailedLedgerPostIsReportedWithItsReason() {
        assertThat(f(true, "1", "1", "0", "1", "FAILED", "account 4000 missing", false, 0, 0).get(0)).contains("4000");
        assertThat(f(true, "1", "1", "0", "1", "FAILED", null, false, 0, 0).get(0)).endsWith("ledger.");
    }

    @Test void skippedOrUnknownLedgerStatusIsNotAFinding() {
        assertThat(f(true, "1", "1", "0", "1", "SKIPPED", null, false, 0, 0)).isEmpty();
        assertThat(f(true, "1", "1", "0", "1", null, null, false, 0, 0)).isEmpty();
    }

    @Test void paymentRecordGapsAreOnlyReportedWhenRecordsAreKept() {
        List<String> kept = f(true, "1", "1", "0", "1", "POSTED", null, true, 2, 1);
        assertThat(kept).hasSize(2);
        assertThat(kept.get(0)).startsWith("1 sale has");
        assertThat(kept.get(1)).startsWith("2 sales have");
        assertThat(f(true, "1", "1", "0", "1", "POSTED", null, false, 5, 5)).isEmpty();
    }
}
