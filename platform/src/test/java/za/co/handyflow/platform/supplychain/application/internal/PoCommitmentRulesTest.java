package za.co.handyflow.platform.supplychain.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.supplychain.domain.enums.PoStatus;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class PoCommitmentRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static void eq(String expected, BigDecimal actual) { assertEquals(0, new BigDecimal(expected).compareTo(actual)); }

    @Test void draftAndPendingCommitNothing() {
        eq("0", PoCommitmentRules.desired(PoStatus.DRAFT, d("1000"), null, d("1")));
        eq("0", PoCommitmentRules.desired(PoStatus.PENDING_APPROVAL, d("1000"), null, d("1")));
    }

    @Test void approvedOrderCommitsItsSubtotal() {
        eq("1000", PoCommitmentRules.desired(PoStatus.APPROVED, d("1000"), null, d("1")));
        eq("1000", PoCommitmentRules.desired(PoStatus.PARTIALLY_RECEIVED, d("1000"), d("0"), null));
    }

    @Test void invoicedPartIsReleasedAndNeverGoesBelowZero() {
        eq("600", PoCommitmentRules.desired(PoStatus.SENT, d("1000"), d("400"), d("1")));
        eq("0", PoCommitmentRules.desired(PoStatus.INVOICED, d("1000"), d("1100"), d("1")));
    }

    @Test void cancelledReleasesEverything() {
        eq("0", PoCommitmentRules.desired(PoStatus.CANCELLED, d("1000"), null, d("1")));
    }

    @Test void foreignOrderIsConvertedToBaseCurrency() {
        eq("1480.00", PoCommitmentRules.desired(PoStatus.APPROVED, d("100"), d("20"), d("18.5")));
    }

    @Test void deltaIsTheStepFromWhatIsCommitted() {
        eq("1000", PoCommitmentRules.delta(null, d("1000")));
        eq("-400", PoCommitmentRules.delta(d("1000"), d("600")));
        assertEquals(0, PoCommitmentRules.delta(d("600"), d("600")).signum());
    }
}
