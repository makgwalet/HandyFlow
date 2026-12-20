package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

class PosTaxDocRulesTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }

    @Test
    void aBusinessThatIsNotVatRegisteredGetsAPlainReceiptOrCreditSlip() {
        assertThat(PosTaxDocRules.kind(false, false, b("9000"))).isEqualTo(PosTaxDocRules.Kind.RECEIPT);
        assertThat(PosTaxDocRules.kind(false, true, b("10"))).isEqualTo(PosTaxDocRules.Kind.CREDIT_SLIP);
        assertThat(PosTaxDocRules.Kind.RECEIPT.showsVat()).isFalse();
    }

    @Test
    void aVatVendorsDocumentFollowsTheAmount() {
        assertThat(PosTaxDocRules.kind(true, false, b("50.00"))).isEqualTo(PosTaxDocRules.Kind.TILL_SLIP);
        assertThat(PosTaxDocRules.kind(true, false, b("50.01"))).isEqualTo(PosTaxDocRules.Kind.ABRIDGED_TAX_INVOICE);
        assertThat(PosTaxDocRules.kind(true, false, b("5000.00"))).isEqualTo(PosTaxDocRules.Kind.ABRIDGED_TAX_INVOICE);
        assertThat(PosTaxDocRules.kind(true, false, b("5000.01"))).isEqualTo(PosTaxDocRules.Kind.TAX_INVOICE);
    }

    @Test
    void aRefundByAVatVendorIsACreditNoteWhateverTheAmount() {
        assertThat(PosTaxDocRules.kind(true, true, b("10"))).isEqualTo(PosTaxDocRules.Kind.CREDIT_NOTE);
        assertThat(PosTaxDocRules.kind(true, true, b("9000"))).isEqualTo(PosTaxDocRules.Kind.CREDIT_NOTE);
    }

    @Test
    void onlyAFullTaxInvoiceNeedsTheBuyersDetails() {
        assertThat(PosTaxDocRules.buyerMissing(PosTaxDocRules.Kind.TAX_INVOICE, "", null)).hasSize(2);
        assertThat(PosTaxDocRules.buyerMissing(PosTaxDocRules.Kind.TAX_INVOICE, "Bob", "1 Street")).isEmpty();
        assertThat(PosTaxDocRules.buyerMissing(PosTaxDocRules.Kind.ABRIDGED_TAX_INVOICE, "", null)).isEmpty();
    }

    @Test
    void anUnknownFormatIsA4() {
        assertThat(PosTaxDocRules.format("slip")).isEqualTo("SLIP");
        assertThat(PosTaxDocRules.format("postcard")).isEqualTo("A4");
        assertThat(PosTaxDocRules.format(null)).isEqualTo("A4");
    }
}
