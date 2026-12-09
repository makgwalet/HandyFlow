package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.EngagementWorkRules;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EngagementWorkRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);

    @Test void lettersAreEditableOnlyAsDrafts() {
        assertNull(EngagementWorkRules.letterEditProblem("DRAFT"));
        assertNotNull(EngagementWorkRules.letterEditProblem("ISSUED"));
        assertNotNull(EngagementWorkRules.letterEditProblem("SIGNED"));
        assertNotNull(EngagementWorkRules.letterBodyProblem(" "));
        assertNull(EngagementWorkRules.letterBodyProblem("Dear client"));
        assertNotNull(EngagementWorkRules.letterBodyProblem("x".repeat(50_001)));
    }

    @Test void aLetterIsIssuedByAnotherPartnerOnceTheEngagementIsRunning() {
        assertNull(EngagementWorkRules.letterIssueProblem("ACCEPTED", "u1", "u2", List.of("ENGAGEMENT_PARTNER")));
        assertNotNull(EngagementWorkRules.letterIssueProblem("ACCEPTED", "u1", "u1", List.of("ENGAGEMENT_PARTNER")));   // author cannot issue
        assertNotNull(EngagementWorkRules.letterIssueProblem("ACCEPTED", "u1", "u2", List.of("AUDIT_ASSOCIATE")));
        assertNotNull(EngagementWorkRules.letterIssueProblem("PROPOSAL", "u1", "u2", List.of("ENGAGEMENT_PARTNER")));
        assertNotNull(EngagementWorkRules.letterIssueProblem("COMPLETED", "u1", "u2", List.of("ENGAGEMENT_PARTNER")));
    }

    @Test void signingNeedsAnIssuedLetterAWhoAndAPastDate() {
        assertNull(EngagementWorkRules.letterSignProblem("ISSUED", TODAY, "J Smith", TODAY));
        assertNotNull(EngagementWorkRules.letterSignProblem("DRAFT", TODAY, "J Smith", TODAY));
        assertNotNull(EngagementWorkRules.letterSignProblem("SIGNED", TODAY, "J Smith", TODAY));
        assertNotNull(EngagementWorkRules.letterSignProblem("ISSUED", TODAY, " ", TODAY));
        assertNotNull(EngagementWorkRules.letterSignProblem("ISSUED", null, "J Smith", TODAY));
        assertNotNull(EngagementWorkRules.letterSignProblem("ISSUED", TODAY.plusDays(1), "J Smith", TODAY));
    }

    @Test void hoursAndDays() {
        assertNull(EngagementWorkRules.hoursProblem(new BigDecimal("7.5")));
        assertNotNull(EngagementWorkRules.hoursProblem(BigDecimal.ZERO));
        assertNotNull(EngagementWorkRules.hoursProblem(new BigDecimal("-1")));
        assertNotNull(EngagementWorkRules.hoursProblem(new BigDecimal("24.5")));
        assertNotNull(EngagementWorkRules.hoursProblem(new BigDecimal("1.234")));
        assertNull(EngagementWorkRules.dayTotalProblem(new BigDecimal("16"), new BigDecimal("8")));
        assertNotNull(EngagementWorkRules.dayTotalProblem(new BigDecimal("16"), new BigDecimal("8.25")));
    }

    @Test void timeIsLoggedWhileTheEngagementRunsAndNotInTheFuture() {
        for (String s : List.of("ACCEPTED", "PLANNING", "FIELDWORK", "REVIEW", "REPORTING")) assertNull(EngagementWorkRules.timeStatusProblem(s));
        for (String s : List.of("PROPOSAL", "ACCEPTANCE_PENDING", "DECLINED", "COMPLETED", "ARCHIVED")) assertNotNull(EngagementWorkRules.timeStatusProblem(s));
        assertNull(EngagementWorkRules.workDateProblem(TODAY, TODAY));
        assertNotNull(EngagementWorkRules.workDateProblem(TODAY.plusDays(1), TODAY));
        assertNotNull(EngagementWorkRules.workDateProblem(null, TODAY));
    }

    @Test void budgetsAndUsage() {
        assertNull(EngagementWorkRules.budgetProblem(new BigDecimal("120"), new BigDecimal("50000")));
        assertNull(EngagementWorkRules.budgetProblem(null, null));
        assertNotNull(EngagementWorkRules.budgetProblem(new BigDecimal("-1"), null));
        assertNotNull(EngagementWorkRules.budgetProblem(null, new BigDecimal("-5")));
        assertEquals(Integer.valueOf(50), EngagementWorkRules.usedPercent(new BigDecimal("60"), new BigDecimal("120")));
        assertEquals(Integer.valueOf(125), EngagementWorkRules.usedPercent(new BigDecimal("150"), new BigDecimal("120")));
        assertNull(EngagementWorkRules.usedPercent(new BigDecimal("10"), null));
        assertNull(EngagementWorkRules.usedPercent(new BigDecimal("10"), BigDecimal.ZERO));
    }
}
