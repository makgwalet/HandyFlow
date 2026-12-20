package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ApplicationRulesTest {
    @Test void noConsentBlocksChecks() {
        assertNotNull(ApplicationRules.consentProblem(null));
        assertNull(ApplicationRules.consentProblem(OffsetDateTime.now()));
    }
    @Test void affordability() {
        BigDecimal max = ApplicationRules.DEFAULT_MAX_RENT_SHARE;
        assertEquals("PASS", ApplicationRules.affordability(new BigDecimal("30000"), new BigDecimal("9000"), max));
        assertEquals("REVIEW", ApplicationRules.affordability(new BigDecimal("30000"), new BigDecimal("11000"), max));
        assertEquals("FAIL", ApplicationRules.affordability(new BigDecimal("30000"), new BigDecimal("15000"), max));
        assertEquals("REVIEW", ApplicationRules.affordability(null, new BigDecimal("9000"), max));
    }
    @Test void approvalNeedsChecksAndNoFail() {
        assertNotNull(ApplicationRules.approvalProblem(List.of(), null));
        assertNotNull(ApplicationRules.approvalProblem(List.of("PASS", "FAIL"), "ok then"));
        assertNotNull(ApplicationRules.approvalProblem(List.of("REVIEW"), null));
        assertNull(ApplicationRules.approvalProblem(List.of("REVIEW"), "Employer letter seen"));
        assertNull(ApplicationRules.approvalProblem(List.of("PASS"), null));
    }
    @Test void steps() {
        assertTrue(ApplicationRules.canMove("NEW", "SCREENING"));
        assertTrue(ApplicationRules.canMove("APPROVED", "CONVERTED"));
        assertFalse(ApplicationRules.canMove("DECLINED", "APPROVED"));
        assertFalse(ApplicationRules.canMove("NEW", "CONVERTED"));
    }
    @Test void purge() {
        OffsetDateTime now = OffsetDateTime.now();
        assertTrue(ApplicationRules.purgeable("DECLINED", now.minusDays(181), now));
        assertFalse(ApplicationRules.purgeable("DECLINED", now.minusDays(30), now));
        assertFalse(ApplicationRules.purgeable("APPROVED", now.minusDays(400), now));
    }
    @Test void mask() { assertEquals("*********3456", ApplicationRules.maskId("1234567893456")); assertEquals("****", ApplicationRules.maskId("12")); }
}
