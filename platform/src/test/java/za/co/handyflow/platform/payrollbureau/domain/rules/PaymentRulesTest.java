package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PaymentRulesTest {
    private final UUID maker = UUID.randomUUID(), other = UUID.randomUUID();
    private final LocalDate today = LocalDate.of(2026, 12, 20), made = LocalDate.of(2026, 12, 18);

    @Test void anotherPersonMaySend() { assertNull(PaymentRules.sendProblem(true, "MADE", maker, other, false)); }
    @Test void theMakerMayNotSend() { assertNotNull(PaymentRules.sendProblem(true, "MADE", maker, maker, false)); }
    @Test void anAdministratorMaySendOwnFile() { assertNull(PaymentRules.sendProblem(true, "MADE", maker, maker, true)); }
    @Test void aReplacedFileCannotBeSent() { assertNotNull(PaymentRules.sendProblem(false, "MADE", maker, other, false)); }
    @Test void aSentFileCannotBeSentAgain() { assertNotNull(PaymentRules.sendProblem(true, "SENT", maker, other, false)); }

    @Test void paidNeedsSentFirst() { assertNotNull(PaymentRules.paidProblem(true, "MADE", maker, other, false, "REF123", today, made, today)); }
    @Test void paidWithReferenceAndDay() { assertNull(PaymentRules.paidProblem(true, "SENT", maker, other, false, "REF123", today, made, today)); }
    @Test void theMakerMayNotConfirm() { assertNotNull(PaymentRules.paidProblem(true, "SENT", maker, maker, false, "REF123", today, made, today)); }
    @Test void paidNeedsAReference() {
        assertNotNull(PaymentRules.paidProblem(true, "SENT", maker, other, false, null, today, made, today));
        assertNotNull(PaymentRules.paidProblem(true, "SENT", maker, other, false, " a ", today, made, today));
    }
    @Test void paidDayChecks() {
        assertNotNull(PaymentRules.paidProblem(true, "SENT", maker, other, false, "REF123", today.plusDays(1), made, today));
        assertNotNull(PaymentRules.paidProblem(true, "SENT", maker, other, false, "REF123", made.minusDays(1), made, today));
        assertNotNull(PaymentRules.paidProblem(true, "SENT", maker, other, false, "REF123", null, made, today));
    }
    @Test void aPaidFileCannotBePaidAgain() { assertNotNull(PaymentRules.paidProblem(true, "PAID", maker, other, false, "REF123", today, made, today)); }

    @Test void onlyASentFileCanBeTakenBack() {
        assertNull(PaymentRules.unsendProblem("SENT", "Wrong bank account used"));
        assertNotNull(PaymentRules.unsendProblem("PAID", "Wrong bank account used"));
        assertNotNull(PaymentRules.unsendProblem("SENT", "no"));
    }
    @Test void aNewFileIsRefusedOnceSent() {
        assertNull(PaymentRules.replaceProblem("MADE"));
        assertNotNull(PaymentRules.replaceProblem("SENT"));
        assertNotNull(PaymentRules.replaceProblem("PAID"));
    }

    @Test void returnedPaymentRules() {
        BigDecimal a = new BigDecimal("1000.00");
        assertNull(PaymentRules.returnProblem("PAID", "Account closed", a, false, true));
        assertNull(PaymentRules.returnProblem("SENT", "Account closed", a, false, true));
        assertNotNull(PaymentRules.returnProblem("MADE", "Account closed", a, false, true));
        assertNotNull(PaymentRules.returnProblem("PAID", "Account closed", a, true, true));
        assertNotNull(PaymentRules.returnProblem("PAID", "Account closed", a, false, false));
        assertNotNull(PaymentRules.returnProblem("PAID", "Account closed", BigDecimal.ZERO, false, true));
        assertNotNull(PaymentRules.returnProblem("PAID", "x", a, false, true));
    }
    @Test void repayRules() {
        LocalDate returned = LocalDate.of(2026, 12, 19);
        assertNull(PaymentRules.repayProblem("RETURNED", "EFT 991", today, returned, today));
        assertNotNull(PaymentRules.repayProblem("REPAID", "EFT 991", today, returned, today));
        assertNotNull(PaymentRules.repayProblem("RETURNED", "", today, returned, today));
        assertNotNull(PaymentRules.repayProblem("RETURNED", "EFT 991", today.plusDays(1), returned, today));
        assertNotNull(PaymentRules.repayProblem("RETURNED", "EFT 991", returned.minusDays(1), returned, today));
    }
    @Test void stateAndOverdue() {
        assertEquals("NO_FILE", PaymentRules.state(false, "MADE"));
        assertEquals("SENT", PaymentRules.state(true, "SENT"));
        assertTrue(PaymentRules.overdue(today.minusDays(1), "SENT", today));
        assertFalse(PaymentRules.overdue(today, "SENT", today));
        assertFalse(PaymentRules.overdue(today.minusDays(5), "PAID", today));
        assertTrue(PaymentRules.overdue(today.minusDays(1), "NO_FILE", today));
    }
    @Test void oldPaidRunsDropOffTheList() {
        assertFalse(PaymentRules.listed(today.minusDays(90), "PAID", 0, today, 60));
        assertTrue(PaymentRules.listed(today.minusDays(30), "PAID", 0, today, 60));
        assertTrue(PaymentRules.listed(today.minusDays(90), "SENT", 0, today, 60));
        assertTrue(PaymentRules.listed(today.minusDays(90), "PAID", 1, today, 60));
    }
}
