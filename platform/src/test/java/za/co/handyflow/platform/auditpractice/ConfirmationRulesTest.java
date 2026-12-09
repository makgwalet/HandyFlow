package za.co.handyflow.platform.auditpractice;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.auditpractice.application.internal.ConfirmationRules;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ConfirmationRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 9);
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test
    void aConfirmationNeedsATypeAndAParty() {
        assertNull(ConfirmationRules.detailProblem("BANK", "First Bank", "zar", d("1000")));
        assertNotNull(ConfirmationRules.detailProblem("X", "First Bank", null, null));
        assertNotNull(ConfirmationRules.detailProblem("BANK", " ", null, null));
        assertNotNull(ConfirmationRules.detailProblem("BANK", "First Bank", "RAND", null));
        assertNull(ConfirmationRules.detailProblem("LEGAL", "Smith Attorneys", null, null));
    }

    @Test
    void sendingNeedsARealDateAndOnlyADraftIsSent() {
        assertNull(ConfirmationRules.sendProblem("DRAFT", TODAY, TODAY.plusDays(14), TODAY));
        assertNotNull(ConfirmationRules.sendProblem("SENT", TODAY, null, TODAY));
        assertNotNull(ConfirmationRules.sendProblem("DRAFT", null, null, TODAY));
        assertNotNull(ConfirmationRules.sendProblem("DRAFT", TODAY.plusDays(1), null, TODAY));
        assertNotNull(ConfirmationRules.sendProblem("DRAFT", TODAY, TODAY.minusDays(1), TODAY));
    }

    @Test
    void aReplyThatDiffersNeedsItsExplanation() {
        LocalDate sent = TODAY.minusDays(10);
        assertNull(ConfirmationRules.replyProblem("SENT", sent, TODAY, d("1000.00"), d("1000"), null, TODAY));
        assertNotNull(ConfirmationRules.replyProblem("SENT", sent, TODAY, d("1000"), d("900"), " ", TODAY));
        assertNull(ConfirmationRules.replyProblem("SENT", sent, TODAY, d("1000"), d("900"), "Cheque in transit", TODAY));
        assertNotNull(ConfirmationRules.replyProblem("SENT", sent, TODAY, d("1000"), null, null, TODAY));
        assertNull(ConfirmationRules.replyProblem("SENT", sent, TODAY, null, null, null, TODAY));
        assertNotNull(ConfirmationRules.replyProblem("SENT", sent, sent.minusDays(1), null, null, null, TODAY));
        assertNotNull(ConfirmationRules.replyProblem("DRAFT", sent, TODAY, null, null, null, TODAY));
        assertNull(ConfirmationRules.replyProblem("NO_REPLY", sent, TODAY, null, null, null, TODAY));
    }

    @Test
    void noReplyNeedsAlternativeProcedures_cancelNeedsAReason() {
        assertNull(ConfirmationRules.noReplyProblem("SENT", "Inspected subsequent receipts"));
        assertNotNull(ConfirmationRules.noReplyProblem("SENT", " "));
        assertNotNull(ConfirmationRules.noReplyProblem("DRAFT", "x"));
        assertNull(ConfirmationRules.cancelProblem("DRAFT", "Balance is nil"));
        assertNotNull(ConfirmationRules.cancelProblem("DRAFT", ""));
        assertNotNull(ConfirmationRules.cancelProblem("REPLIED", "x"));
    }

    @Test
    void differenceAndOverdue() {
        assertEquals(0, d("-100").compareTo(ConfirmationRules.difference(d("1000"), d("900"))));
        assertNull(ConfirmationRules.difference(null, d("900")));
        assertFalse(ConfirmationRules.differs(d("1000.00"), d("1000")));
        assertTrue(ConfirmationRules.overdue("SENT", TODAY.minusDays(1), TODAY));
        assertFalse(ConfirmationRules.overdue("SENT", TODAY, TODAY));
        assertFalse(ConfirmationRules.overdue("REPLIED", TODAY.minusDays(9), TODAY));
        assertNull(ConfirmationRules.editProblem("DRAFT"));
        assertNotNull(ConfirmationRules.editProblem("SENT"));
    }
}
