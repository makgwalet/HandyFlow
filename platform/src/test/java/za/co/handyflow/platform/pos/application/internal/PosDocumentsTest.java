package za.co.handyflow.platform.pos.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.pos.application.internal.PosDocuments.*;
import za.co.handyflow.platform.shared.document.DocumentBranding;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class PosDocumentsTest {
    private static BigDecimal b(String s) { return new BigDecimal(s); }
    private final DocumentBranding brand = DocumentBranding.of("Shop", "NAVY", null, null, false);
    private final Business biz = new Business("A&B <Shop>", List.of("1 Main Rd"), "4123456789");
    private final Line line = new Line("<script>x</script> Tea", "SKU1", b("2"), b("10"), b("5"), b("15"), b("23.00"));

    private Doc doc(PosTaxDocRules.Kind k, Buyer buyer, String orig, String reason) {
        return new Doc(k, "POS-1", "1 Dec 2026", "O'Neil", buyer, List.of(line), b("1"), b("3.00"), b("23.00"), "CARD", b("50"), b("27"), orig, orig == null ? null : "1 Dec", reason);
    }

    @Test
    void everythingATypistCanEnterIsEscaped() {
        String h = PosDocuments.document(brand, biz, doc(PosTaxDocRules.Kind.TAX_INVOICE, new Buyer("<b>Bob</b>", "1 St", null), null, null), false);
        assertThat(h).doesNotContain("<script>").doesNotContain("<b>Bob")
                .contains("&lt;script&gt;").contains("A&amp;B &lt;Shop&gt;").contains("O&#39;Neil");
    }

    @Test
    void aFullTaxInvoiceWithoutBuyerDetailsSaysSo() {
        String h = PosDocuments.document(brand, biz, doc(PosTaxDocRules.Kind.TAX_INVOICE, null, null, null), false);
        assertThat(h).contains("Tax invoice").contains("class=\"warn\"").contains("the buyer&#39;s name".replace("&#39;", "'"));
    }

    @Test
    void aVatDocumentShowsVatAndAReceiptDoesNot() {
        String inv = PosDocuments.document(brand, biz, doc(PosTaxDocRules.Kind.ABRIDGED_TAX_INVOICE, null, null, null), false);
        assertThat(inv).contains("Total excluding VAT").contains("VAT no. 4123456789");
        String rec = PosDocuments.document(brand, new Business("X", List.of(), null), doc(PosTaxDocRules.Kind.RECEIPT, null, null, null), false);
        assertThat(rec).doesNotContain("excluding VAT").doesNotContain("VAT no.");
    }

    @Test
    void aCreditNoteLinksTheSaleAndShowsNoChange() {
        String h = PosDocuments.document(brand, biz, doc(PosTaxDocRules.Kind.CREDIT_NOTE, new Buyer("Bob", "1 St", null), "POS-0", "Faulty <b>"), false);
        assertThat(h).contains("Credit note").contains("POS-0 of 1 Dec").contains("Faulty &lt;b&gt;").contains("Total credited").contains("Refunded to")
                .doesNotContain("Tendered").doesNotContain("Change");
    }

    @Test
    void theSlipHasNoPriceColumnAndAn80mmPage() {
        String h = PosDocuments.document(brand, biz, doc(PosTaxDocRules.Kind.TILL_SLIP, null, null, null), true);
        assertThat(h).contains("80mm").doesNotContain(">Price<");
    }

    @Test
    void theZReportShowsTakingsAndTheDrawerDifference() {
        Z z = new Z("S1", LocalDate.of(2026, 12, 1), "Ann", "Bob", "08:00", "17:00", b("100"), b("15"), b("0"), b("115"), 3, 1, b("10"),
                b("500"), b("600"), b("590"), b("-10"), List.of(new Tender("CARD", 2, b("90")), new Tender("CASH", 1, b("25"))));
        String h = PosDocuments.zReport(brand, biz, z, false);
        assertThat(h).contains("Z-report").contains("Takings by payment method").contains("Short by").contains("Manager");
    }
}
