package za.co.handyflow.platform.recruitmentagency.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/** How credit notes change what an invoice owes. */
class RecAgencyInvoiceCreditTest {

    private static RecAgencyInvoice invoice() {
        return RecAgencyInvoice.create(UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(), "RAI00001", "Placement fee",
                LocalDate.now(), LocalDate.now().plusDays(30), new BigDecimal("1000.00"), new BigDecimal("150.00"));
    }

    @Test
    void aPartCreditLowersTheBalance() {
        RecAgencyInvoice inv = invoice();
        inv.markSent();
        inv.applyCredit(new BigDecimal("400.00"));
        assertThat(inv.balance()).isEqualByComparingTo("750.00");
        assertThat(inv.getStatus()).isEqualTo("SENT");
    }

    @Test
    void aFullCreditMarksItCredited() {
        RecAgencyInvoice inv = invoice();
        inv.markSent();
        inv.applyCredit(new BigDecimal("1150.00"));
        assertThat(inv.getStatus()).isEqualTo("CREDITED");
        assertThat(inv.balance()).isEqualByComparingTo("0");
    }

    @Test
    void creditingClearsTheCreditNoteNeededFlag() {
        RecAgencyInvoice inv = invoice();
        inv.markSent();
        inv.flagForCreditNote("Candidate left on day 20");
        inv.applyCredit(new BigDecimal("100.00"));
        assertThat(inv.isCreditNoteRequired()).isFalse();
        assertThat(inv.getCreditNoteReason()).isNull();
    }

    @Test
    void creditPlusPaymentCanSettleTheInvoice() {
        RecAgencyInvoice inv = invoice();
        inv.markSent();
        inv.recordPayment(new BigDecimal("650.00"));
        inv.applyCredit(new BigDecimal("500.00"));
        assertThat(inv.getStatus()).isEqualTo("PAID");
        assertThat(inv.balance()).isEqualByComparingTo("0");
    }

    @Test
    void creditingAnAlreadyPaidInvoiceLeavesARefundDue() {
        RecAgencyInvoice inv = invoice();
        inv.markSent();
        inv.recordPayment(new BigDecimal("1150.00"));
        inv.applyCredit(new BigDecimal("575.00"));
        assertThat(inv.refundDue()).isEqualByComparingTo("575.00");
        assertThat(inv.balance()).isEqualByComparingTo("0");
    }
}
