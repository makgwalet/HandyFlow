package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class FeeNoteCreditRulesTest {
    static BigDecimal n(String s) { return new BigDecimal(s); }

    @Test void creditOnSentNote() { assertDoesNotThrow(() -> FeeNoteRules.checkCanCredit("SENT", "FN-2026-00001", n("1000"), n("0"), n("250.50"), "Billed twice")); }
    @Test void creditOnPaidNoteIsAllowed() { assertDoesNotThrow(() -> FeeNoteRules.checkCanCredit("PAID", "FN-2026-00001", n("1000"), n("0"), n("100"), "Discount agreed")); }
    @Test void draftCannotBeCredited() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkCanCredit("DRAFT", "FN-1", n("1000"), n("0"), n("100"), "Because")); }
    @Test void taxInvoiceUsesCreditNote() {
        var ex = assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkCanCredit("SENT", "TI-000042", n("1000"), n("0"), n("100"), "Because"));
        assertEquals("USE_CREDIT_NOTE", ex.getErrorCode());
    }
    @Test void cannotCreditMoreThanTheNote() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkCanCredit("SENT", "FN-1", n("1000"), n("900"), n("200"), "Because")); }
    @Test void reasonNeeded() { assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkCanCredit("SENT", "FN-1", n("1000"), n("0"), n("100"), "no")); }
    @Test void zeroAndThreeDecimals() {
        assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkCanCredit("SENT", "FN-1", n("1000"), n("0"), n("0"), "Because"));
        assertThrows(HandyFlowException.class, () -> FeeNoteRules.checkCanCredit("SENT", "FN-1", n("1000"), n("0"), n("1.005"), "Because"));
    }
    @Test void refundDueIsWhatWasOverpaid() {
        assertEquals("0", FeeNoteRules.refundDue(n("1000"), n("400"), n("100")).toPlainString());
        assertEquals("300", FeeNoteRules.refundDue(n("1000"), n("1000"), n("300")).toPlainString());
        assertEquals("1000", FeeNoteRules.refundDue(n("1000"), n("1000"), n("1000")).toPlainString());
    }
}
