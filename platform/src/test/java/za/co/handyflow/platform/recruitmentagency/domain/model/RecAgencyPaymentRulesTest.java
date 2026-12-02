package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.HandyFlowException;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** When a payment may be recorded against an invoice. */
class RecAgencyPaymentRulesTest {

    private static final BigDecimal BALANCE = new BigDecimal("1150.00");

    private static void refused(String status, boolean creditNote, BigDecimal balance, BigDecimal amount, String code) {
        assertThatThrownBy(() -> RecAgencyPaymentRules.check(status, creditNote, balance, amount))
                .isInstanceOf(HandyFlowException.class).hasFieldOrPropertyWithValue("errorCode", code);
    }

    @Test
    void aSentInvoiceTakesAPaymentUpToItsBalance() {
        RecAgencyPaymentRules.check("SENT", false, BALANCE, new BigDecimal("500.00"));
        RecAgencyPaymentRules.check("PARTIAL", false, BALANCE, BALANCE);          // exactly the balance is fine
        RecAgencyPaymentRules.check("OVERDUE", false, BALANCE, new BigDecimal("0.01"));
    }

    @Test
    void moreThanTheBalanceIsRefused() {
        refused("SENT", false, BALANCE, new BigDecimal("1150.01"), "OVERPAYMENT");
    }

    @Test
    void aDraftInvoiceMustBeSentFirst() {
        refused("DRAFT", false, BALANCE, new BigDecimal("100"), "INVOICE_NOT_SENT");
    }

    @Test
    void aPaidInvoiceTakesNothingMore() {
        refused("PAID", false, BigDecimal.ZERO, new BigDecimal("1"), "ALREADY_PAID");
    }

    @Test
    void aZeroOrMissingAmountIsRefused() {
        refused("SENT", false, BALANCE, BigDecimal.ZERO, "INVALID_AMOUNT");
        refused("SENT", false, BALANCE, new BigDecimal("-5"), "INVALID_AMOUNT");
        refused("SENT", false, BALANCE, null, "INVALID_AMOUNT");
    }

    @Test
    void anInvoiceWaitingForACreditNoteTakesNoPayments() {
        refused("SENT", true, BALANCE, new BigDecimal("100"), "CREDIT_NOTE_PENDING");
    }

    @Test
    void aFullyCreditedInvoiceTakesNothing() {
        refused("CREDITED", false, BigDecimal.ZERO, new BigDecimal("1"), "INVOICE_CREDITED");
    }
}
