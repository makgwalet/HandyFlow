package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class SubcontractClaimRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static ClaimRules.Totals t(String gross, String due) { return new ClaimRules.Totals(d(gross), d("0"), d(gross), d(due)); }

    @Test void newClaimNeedsIssuedOrderAndNoOpenClaim() {
        assertNull(SubcontractClaimRules.newClaimProblem("ISSUED", false));
        assertNotNull(SubcontractClaimRules.newClaimProblem("DRAFT", false));
        assertNotNull(SubcontractClaimRules.newClaimProblem("ISSUED", true));
    }

    @Test void certifyNeedsAmountAndReasonWhenBlocked() {
        assertNull(SubcontractClaimRules.certifyProblem("DRAFT", t("100", "100"), false, null));
        assertNotNull(SubcontractClaimRules.certifyProblem("CERTIFIED", t("100", "100"), false, null));
        assertNotNull(SubcontractClaimRules.certifyProblem("DRAFT", t("0", "0"), false, null));
        assertNotNull(SubcontractClaimRules.certifyProblem("DRAFT", t("100", "-5"), false, null));
        assertNotNull(SubcontractClaimRules.certifyProblem("DRAFT", t("100", "100"), true, " "));
        assertNull(SubcontractClaimRules.certifyProblem("DRAFT", t("100", "100"), true, "Letter on its way"));
    }

    @Test void billRules() {
        assertNull(SubcontractClaimRules.billProblem("CERTIFIED", d("100"), d("15")));
        assertNull(SubcontractClaimRules.billProblem("CERTIFIED", d("100"), null));
        assertNotNull(SubcontractClaimRules.billProblem("DRAFT", d("100"), null));
        assertNotNull(SubcontractClaimRules.billProblem("CERTIFIED", d("0"), null));
        assertNotNull(SubcontractClaimRules.billProblem("CERTIFIED", d("100"), d("101")));
        assertNotNull(SubcontractClaimRules.billProblem("CERTIFIED", d("100"), d("-1")));
    }

    @Test void cancelRules() {
        assertNull(SubcontractClaimRules.cancelProblem("DRAFT"));
        assertNull(SubcontractClaimRules.cancelProblem("CERTIFIED"));
        assertNotNull(SubcontractClaimRules.cancelProblem("BILLED"));
        assertNotNull(SubcontractClaimRules.cancelProblem("CANCELLED"));
    }

    @Test void claimedAmountLimits() {
        assertNull(SubcontractClaimRules.claimedProblem(1, d("50"), d("100")));
        assertNull(SubcontractClaimRules.claimedProblem(1, d("100"), d("100")));
        assertNotNull(SubcontractClaimRules.claimedProblem(1, d("100.01"), d("100")));
        assertNotNull(SubcontractClaimRules.claimedProblem(1, d("-1"), d("100")));
    }

    @Test void contraAndRelease() {
        assertEquals(d("70.00"), SubcontractClaimRules.payable(d("100"), d("30")));
        assertNull(SubcontractClaimRules.contraProblem(java.util.List.of("Damage"), java.util.List.of(d("30")), d("100")));
        assertNotNull(SubcontractClaimRules.contraProblem(java.util.List.of(" "), java.util.List.of(d("30")), d("100")));
        assertNotNull(SubcontractClaimRules.contraProblem(java.util.List.of("A"), java.util.List.of(d("0")), d("100")));
        assertNotNull(SubcontractClaimRules.contraProblem(java.util.List.of("A", "B"), java.util.List.of(d("60"), d("50")), d("100")));
        assertNull(SubcontractClaimRules.releaseProblem("ISSUED", d("50"), d("50"), d("7.5"), "Practical completion"));
        assertNotNull(SubcontractClaimRules.releaseProblem("DRAFT", d("50"), d("50"), null, "x"));
        assertNotNull(SubcontractClaimRules.releaseProblem("ISSUED", d("50.01"), d("50"), null, "x"));
        assertNotNull(SubcontractClaimRules.releaseProblem("ISSUED", d("0"), d("50"), null, "x"));
        assertNotNull(SubcontractClaimRules.releaseProblem("ISSUED", d("10"), d("50"), d("11"), "x"));
        assertNotNull(SubcontractClaimRules.releaseProblem("ISSUED", d("10"), d("50"), null, ""));
    }
}
