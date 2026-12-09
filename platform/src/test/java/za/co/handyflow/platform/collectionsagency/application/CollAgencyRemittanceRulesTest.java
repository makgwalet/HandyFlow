package za.co.handyflow.platform.collectionsagency.application;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.collectionsagency.application.internal.CollAgencyRemittanceRules;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CollAgencyRemittanceRulesTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void nothingHeldCannotBeRequested() {
        assertNotNull(CollAgencyRemittanceRules.requestProblem(BigDecimal.ZERO));
        assertNotNull(CollAgencyRemittanceRules.requestProblem(null));
        assertNull(CollAgencyRemittanceRules.requestProblem(d("10")));
    }

    @Test
    void differentPersonWithReferenceCanApprove() {
        assertNull(CollAgencyRemittanceRules.approvalProblem("PENDING", A, B, false, null, "EFT-9", d("100"), d("100")));
    }

    @Test
    void paymentReferenceIsRequired() {
        assertNotNull(CollAgencyRemittanceRules.approvalProblem("PENDING", A, B, false, null, " ", d("100"), d("100")));
    }

    @Test
    void sameUserNeedsSettingAndReason() {
        assertNotNull(CollAgencyRemittanceRules.approvalProblem("PENDING", A, A, false, "sole user", "EFT-9", d("100"), d("100")));
        assertNotNull(CollAgencyRemittanceRules.approvalProblem("PENDING", A, A, true, " ", "EFT-9", d("100"), d("100")));
        assertNull(CollAgencyRemittanceRules.approvalProblem("PENDING", A, A, true, "sole user", "EFT-9", d("100"), d("100")));
    }

    @Test
    void decidedOrChangedRequestsCannotBeApproved() {
        assertNotNull(CollAgencyRemittanceRules.approvalProblem("APPROVED", A, B, false, null, "EFT-9", d("100"), d("100")));
        assertNotNull(CollAgencyRemittanceRules.approvalProblem("PENDING", A, B, false, null, "EFT-9", d("100"), d("120")));
    }
}
