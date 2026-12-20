package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.domain.model.GlAuditRules.*;

class GlAuditRulesTest {
    private static final PropertyGlRules.Codes C = new PropertyGlRules.Codes("1100", "4000", "4100", "2100", "2500");
    private static BigDecimal bd(String s) { return new BigDecimal(s); }
    private static Actual dr(String a, String n) { return new Actual(a, bd(n), BigDecimal.ZERO); }
    private static Actual cr(String a, String n) { return new Actual(a, BigDecimal.ZERO, bd(n)); }

    @Test void aJournalPostedByTheCurrentRulesMatches() {
        var exp = PropertyGlRules.lines("CHARGE", false, "RENT", bd("1000.00"), bd("150.00"), bd("1150.00"), C);
        assertTrue(matches(exp, List.of(dr("1100", "1150.00"), cr("4000", "1000.00"), cr("2100", "150.00"))));
        assertTrue(matches(exp, List.of(cr("2100", "150.00"), dr("1100", "1150.00"), cr("4000", "1000.00"))));   // order does not matter
    }

    @Test void turnoverPostedToOtherIncomeIsDifferent() {
        var exp = PropertyGlRules.lines("CHARGE", false, "TURNOVER", bd("500.00"), bd("0"), bd("500.00"), C);
        assertFalse(matches(exp, List.of(dr("1100", "500.00"), cr("4100", "500.00"))));
        assertTrue(matches(exp, List.of(dr("1100", "500.00"), cr("4000", "500.00"))));
    }

    @Test void aReceiptMatchesWhateverTheBankGlAccountIs() {
        var exp = PropertyGlRules.lines("RECEIPT", false, null, bd("900.00"), bd("0"), bd("900.00"), C);
        assertTrue(matches(exp, List.of(dr("1010", "900.00"), cr("1100", "900.00"))));
        assertFalse(matches(exp, List.of(dr("1010", "800.00"), cr("1100", "900.00"))));
        assertFalse(matches(exp, List.of(cr("1010", "900.00"), dr("1100", "900.00"))));
    }

    @Test void extraOrMissingLinesDoNotMatch() {
        var exp = PropertyGlRules.lines("CHARGE", false, "RENT", bd("1000.00"), bd("0"), bd("1000.00"), C);
        assertFalse(matches(exp, List.of(dr("1100", "1000.00"))));
        assertFalse(matches(exp, List.of(dr("1100", "1000.00"), cr("4000", "1000.00"), cr("2100", "0.01"))));
    }

    @Test void theRangeMustCoverEveryAffectedTransaction() {
        LocalDate e = LocalDate.of(2026, 3, 5), l = LocalDate.of(2026, 12, 1);
        assertNotNull(rangeProblem(LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 31), e, l));
        assertNotNull(rangeProblem(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 11, 30), e, l));
        assertNotNull(rangeProblem(LocalDate.of(2026, 5, 1), LocalDate.of(2026, 1, 1), e, l));
        assertNull(rangeProblem(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 12, 31), e, l));
        assertNull(rangeProblem(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 12, 31), null, null));
    }

    @Test void onlyPostedAndDraftJournalsAreLive() {
        assertTrue(isLive("POSTED")); assertTrue(isLive("DRAFT")); assertFalse(isLive("REVERSED"));
    }
}
