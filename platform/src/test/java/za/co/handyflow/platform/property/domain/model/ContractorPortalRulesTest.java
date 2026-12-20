package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import static org.junit.jupiter.api.Assertions.*;

class ContractorPortalRulesTest {
    @Test void linkWorksUntilExpiryOrClose() {
        Instant now = Instant.now();
        assertNull(ContractorPortalRules.linkProblem("QUOTING", now.plus(1, ChronoUnit.DAYS), now));
        assertNotNull(ContractorPortalRules.linkProblem("QUOTING", now.minus(1, ChronoUnit.SECONDS), now));
        assertNotNull(ContractorPortalRules.linkProblem("QUOTING", null, now));
        assertNotNull(ContractorPortalRules.linkProblem("CANCELLED", now.plus(1, ChronoUnit.DAYS), now));
        assertNotNull(ContractorPortalRules.linkProblem("COMPLETED", now.plus(1, ChronoUnit.DAYS), now));
    }
    @Test void whatTheContractorMayDo() {
        assertTrue(ContractorPortalRules.canQuote("QUOTING"));
        assertTrue(ContractorPortalRules.canQuote("QUOTED"));
        assertFalse(ContractorPortalRules.canQuote("APPROVED"));
        assertTrue(ContractorPortalRules.canDecline("QUOTING"));
        assertFalse(ContractorPortalRules.canDecline("QUOTED"));
        assertTrue(ContractorPortalRules.canClaim("APPROVED"));
        assertFalse(ContractorPortalRules.canClaim("QUOTED"));
    }
    @Test void claimNeedsAmountAndInvoice() {
        assertNotNull(ContractorPortalRules.claimProblem(null, null, "INV1"));
        assertNotNull(ContractorPortalRules.claimProblem(new BigDecimal("0"), null, "INV1"));
        assertNotNull(ContractorPortalRules.claimProblem(new BigDecimal("100"), new BigDecimal("-1"), "INV1"));
        assertNotNull(ContractorPortalRules.claimProblem(new BigDecimal("100"), null, " "));
        assertNull(ContractorPortalRules.claimProblem(new BigDecimal("100"), new BigDecimal("15"), "INV1"));
    }
}
