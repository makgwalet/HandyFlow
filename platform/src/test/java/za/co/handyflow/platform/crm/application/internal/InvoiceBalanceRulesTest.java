package za.co.handyflow.platform.crm.application.internal;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import org.junit.jupiter.api.Test;

class InvoiceBalanceRulesTest {
    private static BigDecimal d(String v) { return new BigDecimal(v); }

    @Test
    void whatIsOwedIsTotalLessPaidCreditedAndWrittenOff() {
        assertThat(InvoiceBalanceRules.balanceDue(d("1000"), d("300"), d("100"), d("50"))).isEqualByComparingTo(d("550.00"));
    }

    @Test
    void anOverpaidInvoiceOwesNothingNotLessThanNothing() {
        assertThat(InvoiceBalanceRules.balanceDue(d("100"), d("150"), d("0"), d("0"))).isEqualByComparingTo(d("0.00"));
    }

    @Test
    void missingAmountsCountAsZero() {
        assertThat(InvoiceBalanceRules.balanceDue(d("80"), null, null, null)).isEqualByComparingTo(d("80.00"));
    }

    @Test
    void issuedPartPaidAndOverdueInvoicesAreOpenWhileMoneyIsOwed() {
        assertThat(InvoiceBalanceRules.isOpen("ISSUED", d("10"))).isTrue();
        assertThat(InvoiceBalanceRules.isOpen("PARTIALLY_PAID", d("10"))).isTrue();
        assertThat(InvoiceBalanceRules.isOpen("OVERDUE", d("10"))).isTrue();
    }

    @Test
    void anInvoiceThatIsPaidOrWrittenOffOrNothingIsOwedIsNotOpen() {
        assertThat(InvoiceBalanceRules.isOpen("PAID", d("0"))).isFalse();
        assertThat(InvoiceBalanceRules.isOpen("WRITTEN_OFF", d("10"))).isFalse();
        assertThat(InvoiceBalanceRules.isOpen("CANCELLED", d("10"))).isFalse();
        assertThat(InvoiceBalanceRules.isOpen("ISSUED", d("0"))).isFalse();
        assertThat(InvoiceBalanceRules.isOpen(null, d("10"))).isFalse();
    }

    @Test
    void theOldStatusThatInvoicesNeverHadIsNotOpen() {
        assertThat(InvoiceBalanceRules.isOpen("SENT", d("10"))).isFalse();
    }

    @Test
    void aDraftBlocksDeletingTheCustomerEvenWithNothingOwed() {
        assertThat(InvoiceBalanceRules.blocksDelete("DRAFT", d("0"))).isTrue();
        assertThat(InvoiceBalanceRules.blocksDelete("ISSUED", d("5"))).isTrue();
        assertThat(InvoiceBalanceRules.blocksDelete("PAID", d("0"))).isFalse();
        assertThat(InvoiceBalanceRules.blocksDelete("CANCELLED", d("0"))).isFalse();
    }

    @Test
    void draftsAndCancelledInvoicesAreNotWhatTheCustomerWasBilled() {
        assertThat(InvoiceBalanceRules.isBilled("DRAFT")).isFalse();
        assertThat(InvoiceBalanceRules.isBilled("CANCELLED")).isFalse();
        assertThat(InvoiceBalanceRules.isBilled("ISSUED")).isTrue();
        assertThat(InvoiceBalanceRules.isBilled("PAID")).isTrue();
        assertThat(InvoiceBalanceRules.isBilled("WRITTEN_OFF")).isTrue();
    }
}
