package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRefundRules;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyRefundRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void requestWithinOverpaidAndTrustPasses() { assertNull(CollAgencyRefundRules.requestProblem(d("50"), d("80"), d("500"), "Debtor paid twice")); }
    @Test void requestNeedsAPositiveAmount() { assertNotNull(CollAgencyRefundRules.requestProblem(null, d("80"), d("500"), "Debtor paid twice")); assertNotNull(CollAgencyRefundRules.requestProblem(d("0"), d("80"), d("500"), "Debtor paid twice")); }
    @Test void requestRefusedWhenNothingOverpaid() { assertTrue(CollAgencyRefundRules.requestProblem(d("10"), d("0"), d("500"), "Debtor paid twice").contains("no overpaid")); }
    @Test void requestCannotExceedOverpaid() { assertTrue(CollAgencyRefundRules.requestProblem(d("90"), d("80"), d("500"), "Debtor paid twice").contains("more than the overpaid")); }
    @Test void requestCannotExceedTrustHeld() { assertTrue(CollAgencyRefundRules.requestProblem(d("60"), d("80"), d("40"), "Debtor paid twice").contains("held in trust")); }
    @Test void requestNeedsAReason() { assertTrue(CollAgencyRefundRules.requestProblem(d("50"), d("80"), d("500"), " no ").contains("reason")); }

    @Test void differentApproverWithReferencePasses() { assertNull(CollAgencyRefundRules.approvalProblem("PENDING", A, B, false, null, "EFT-1", d("50"), d("80"), d("500"))); }
    @Test void approvalNeedsReference() { assertTrue(CollAgencyRefundRules.approvalProblem("PENDING", A, B, false, null, " ", d("50"), d("80"), d("500")).contains("reference")); }
    @Test void sameApproverRefusedByDefault() { assertTrue(CollAgencyRefundRules.approvalProblem("PENDING", A, A, false, "me", "EFT-1", d("50"), d("80"), d("500")).contains("different person")); }
    @Test void sameApproverNeedsReasonWhenAllowed() {
        assertTrue(CollAgencyRefundRules.approvalProblem("PENDING", A, A, true, " ", "EFT-1", d("50"), d("80"), d("500")).contains("Self-approval"));
        assertNull(CollAgencyRefundRules.approvalProblem("PENDING", A, A, true, "only user", "EFT-1", d("50"), d("80"), d("500")));
    }
    @Test void decidedRequestCannotBeApprovedAgain() { assertTrue(CollAgencyRefundRules.approvalProblem("APPROVED", A, B, false, null, "EFT-1", d("50"), d("80"), d("500")).contains("already")); }
    @Test void approvalRechecksOverpaidAndTrust() {
        assertTrue(CollAgencyRefundRules.approvalProblem("PENDING", A, B, false, null, "EFT-1", d("50"), d("30"), d("500")).contains("overpaid amount"));
        assertTrue(CollAgencyRefundRules.approvalProblem("PENDING", A, B, false, null, "EFT-1", d("50"), d("80"), d("20")).contains("held in trust"));
    }
}
