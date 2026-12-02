package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** What may be credited against an invoice, and how the VAT splits. */
class RecAgencyCreditNoteRulesTest {

    private static final BigDecimal TOTAL = new BigDecimal("1150.00");

    private static void refused(BigDecimal credited, BigDecimal requested, String reason, String code) {
        assertThatThrownBy(() -> RecAgencyCreditNoteRules.check(TOTAL, credited, requested, reason))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void aPartOrTheWholeCanBeCredited() {
        RecAgencyCreditNoteRules.check(TOTAL, BigDecimal.ZERO, new BigDecimal("575.00"), "Candidate left in guarantee");
        RecAgencyCreditNoteRules.check(TOTAL, new BigDecimal("575.00"), new BigDecimal("575.00"), "Second half");
    }

    @Test
    void aReasonIsRequired() {
        refused(BigDecimal.ZERO, new BigDecimal("100"), " ", "REASON_REQUIRED");
        refused(BigDecimal.ZERO, new BigDecimal("100"), null, "REASON_REQUIRED");
    }

    @Test
    void theAmountMustBePositive() {
        refused(BigDecimal.ZERO, BigDecimal.ZERO, "x", "INVALID_AMOUNT");
    }

    @Test
    void youCannotCreditMoreThanIsLeft() {
        refused(new BigDecimal("1000.00"), new BigDecimal("200.00"), "x", "OVER_CREDIT");
    }

    @Test
    void aFullyCreditedInvoiceTakesNoMore() {
        refused(TOTAL, new BigDecimal("1.00"), "x", "ALREADY_CREDITED");
    }

    @Test
    void vatIsCreditedInProportion() {
        assertThat(RecAgencyCreditNoteRules.vatPortion(new BigDecimal("575.00"), new BigDecimal("150.00"), TOTAL))
                .isEqualByComparingTo("75.00");
        assertThat(RecAgencyCreditNoteRules.vatPortion(new BigDecimal("575.00"), BigDecimal.ZERO, TOTAL)).isEqualByComparingTo("0");
    }
}
