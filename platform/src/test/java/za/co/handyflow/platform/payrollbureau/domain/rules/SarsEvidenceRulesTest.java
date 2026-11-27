package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import static org.junit.jupiter.api.Assertions.*;

class SarsEvidenceRulesTest {
    private final LocalDate today = LocalDate.of(2026, 11, 27);

    @Test void states() {
        assertEquals("FILED", SarsEvidenceRules.state(true, today.minusDays(5), today));
        assertEquals("OVERDUE", SarsEvidenceRules.state(false, today.minusDays(1), today));
        assertEquals("PENDING", SarsEvidenceRules.state(false, today, today));
        assertEquals("PENDING", SarsEvidenceRules.state(false, today.plusDays(3), today));
    }
    @Test void missingAcknowledgementOnlyWhenFiled() {
        assertTrue(SarsEvidenceRules.missingAcknowledgement(true, false));
        assertFalse(SarsEvidenceRules.missingAcknowledgement(true, true));
        assertFalse(SarsEvidenceRules.missingAcknowledgement(false, false));
    }
    @Test void lateFiling() {
        assertTrue(SarsEvidenceRules.late(true, today, today.minusDays(1)));
        assertFalse(SarsEvidenceRules.late(true, today, today));
        assertFalse(SarsEvidenceRules.late(false, today, today.minusDays(1)));
        assertFalse(SarsEvidenceRules.late(true, null, today));
    }
    @Test void filingNeedsReferenceAndDay() {
        assertNull(SarsEvidenceRules.filingProblem("EFL-12345", today, today));
        assertNotNull(SarsEvidenceRules.filingProblem(" ", today, today));
        assertNotNull(SarsEvidenceRules.filingProblem("ab", today, today));
        assertNotNull(SarsEvidenceRules.filingProblem("EFL-12345", null, today));
        assertNotNull(SarsEvidenceRules.filingProblem("EFL-12345", today.plusDays(1), today));
        assertNotNull(SarsEvidenceRules.filingProblem("x".repeat(61), today, today));
    }
    @Test void paymentChecks() {
        BigDecimal a = new BigDecimal("12500.50");
        assertNull(SarsEvidenceRules.paymentProblem(a, today, "7000123456", today));
        assertNotNull(SarsEvidenceRules.paymentProblem(BigDecimal.ZERO, today, "7000123456", today));
        assertNotNull(SarsEvidenceRules.paymentProblem(new BigDecimal("1.234"), today, "7000123456", today));
        assertNotNull(SarsEvidenceRules.paymentProblem(a, today.plusDays(1), "7000123456", today));
        assertNotNull(SarsEvidenceRules.paymentProblem(a, null, "7000123456", today));
        assertNotNull(SarsEvidenceRules.paymentProblem(a, today, "", today));
        assertNotNull(SarsEvidenceRules.paymentProblem(null, today, "7000123456", today));
    }
    @Test void outcomeChecks() {
        assertNull(SarsEvidenceRules.outcomeProblem("ACCEPTED", null));
        assertNull(SarsEvidenceRules.outcomeProblem("QUERIED", "Asked for ETI workings"));
        assertNotNull(SarsEvidenceRules.outcomeProblem("QUERIED", ""));
        assertNotNull(SarsEvidenceRules.outcomeProblem("PENALTY", "no"));
        assertNotNull(SarsEvidenceRules.outcomeProblem("WON", "fine"));
        assertNotNull(SarsEvidenceRules.outcomeProblem(null, null));
    }
    @Test void fileChecks() {
        assertNull(SarsEvidenceRules.fileProblem("ACKNOWLEDGEMENT", "ack.pdf", "application/pdf", 1000));
        assertNull(SarsEvidenceRules.fileProblem("PROOF_OF_PAYMENT", "pop.png", "IMAGE/PNG", 1000));
        assertNotNull(SarsEvidenceRules.fileProblem("RECEIPT", "ack.pdf", "application/pdf", 1000));
        assertNotNull(SarsEvidenceRules.fileProblem("OTHER", "x.exe", "application/x-msdownload", 1000));
        assertNotNull(SarsEvidenceRules.fileProblem("OTHER", "ack.pdf", "application/pdf", 0));
        assertNotNull(SarsEvidenceRules.fileProblem("OTHER", "ack.pdf", "application/pdf", 2_000_000));
        assertNotNull(SarsEvidenceRules.fileProblem("OTHER", "", "application/pdf", 10));
        assertNotNull(SarsEvidenceRules.fileProblem("OTHER", "ack.pdf", null, 10));
    }
    @Test void listing() {
        assertTrue(SarsEvidenceRules.listed(today.minusDays(500), "OVERDUE", today, 120, 45));
        assertTrue(SarsEvidenceRules.listed(today.plusDays(10), "PENDING", today, 120, 45));
        assertFalse(SarsEvidenceRules.listed(today.plusDays(100), "PENDING", today, 120, 45));
        assertTrue(SarsEvidenceRules.listed(today.minusDays(30), "FILED", today, 120, 45));
        assertFalse(SarsEvidenceRules.listed(today.minusDays(300), "FILED", today, 120, 45));
        assertFalse(SarsEvidenceRules.listed(null, "PENDING", today, 120, 45));
    }
}
