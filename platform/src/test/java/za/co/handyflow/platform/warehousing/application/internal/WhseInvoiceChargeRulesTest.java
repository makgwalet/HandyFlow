package za.co.handyflow.platform.warehousing.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** The charge list on the invoice PDF (0964): wording, rows, total and the note when the list does not match the handling fee. */
class WhseInvoiceChargeRulesTest {

    private static final String ROOT = "src/main/java/za/co/handyflow/platform/warehousing/";
    private static BigDecimal n(String s) { return new BigDecimal(s); }
    private static WhseInvoiceChargeRules.Charge c(String type, String desc, String qty, String price, String amount) {
        return new WhseInvoiceChargeRules.Charge(LocalDate.of(2026, 12, 5), type, desc, n(qty), n(price), n(amount));
    }
    private static String strip(String src) { return src.replaceAll("(?s)/\\*.*?\\*/", "").replaceAll("//[^\n]*", ""); }

    @Test
    void eventsHavePlainWording() {
        assertThat(WhseInvoiceChargeRules.eventWording("RECEIPT")).isEqualTo("Receipt of goods");
        assertThat(WhseInvoiceChargeRules.eventWording("ORDER")).isEqualTo("Order shipped");
        assertThat(WhseInvoiceChargeRules.eventWording("ORDER_LINE")).isEqualTo("Order lines picked");
        assertThat(WhseInvoiceChargeRules.eventWording("UNIT_PICKED")).isEqualTo("Units picked");
        assertThat(WhseInvoiceChargeRules.eventWording("CARTON_PACKED")).isEqualTo("Cartons packed");
        assertThat(WhseInvoiceChargeRules.eventWording("MANUAL")).isEqualTo("Service");
        assertThat(WhseInvoiceChargeRules.eventWording(null)).isEqualTo("Service");
    }

    @Test
    void aManualChargeShowsItsOwnDescription() {
        assertThat(WhseInvoiceChargeRules.describe(c("MANUAL", "  Labelling pallets ", "3", "1.5", "4.5"))).isEqualTo("Labelling pallets");
        assertThat(WhseInvoiceChargeRules.describe(c("ORDER", null, "1", "5", "5"))).isEqualTo("Order shipped");
        assertThat(WhseInvoiceChargeRules.describe(c("ORDER", "  ", "1", "5", "5"))).isEqualTo("Order shipped");
    }

    @Test
    void rowsAreFormattedAtStoredPrecision() {
        List<WhseInvoiceChargeRules.Row> rows = WhseInvoiceChargeRules.rows(List.of(c("UNIT_PICKED", null, "13.000", "0.7500", "9.7500"), c("ORDER", null, "1", "5", "5")));
        assertThat(rows.get(0).date()).isEqualTo("05 Dec 2026");
        assertThat(rows.get(0).quantity()).isEqualTo("13");
        assertThat(rows.get(0).unitPrice()).isEqualTo("0.75");
        assertThat(rows.get(0).amount()).isEqualTo("9.75");
        assertThat(rows.get(1).unitPrice()).isEqualTo("5.00");
        assertThat(rows.get(1).amount()).isEqualTo("5.00");
        assertThat(WhseInvoiceChargeRules.rows(List.of(c("ORDER", null, "1", "0.1234", "0.1234"))).get(0).unitPrice()).isEqualTo("0.1234");
        assertThat(WhseInvoiceChargeRules.rows(null).isEmpty()).isTrue();
        WhseInvoiceChargeRules.Charge undated = new WhseInvoiceChargeRules.Charge(null, "ORDER", null, n("1"), n("5"), n("5"));
        assertThat(WhseInvoiceChargeRules.rows(List.of(undated)).get(0).date()).isEqualTo("");
    }

    @Test
    void totalIsTheSumOfTheListedAmounts() {
        assertThat(WhseInvoiceChargeRules.total(List.of(c("ORDER", null, "1", "5", "5.1"), c("ORDER", null, "1", "2", "2.2"))).toPlainString()).isEqualTo("7.30");
        assertThat(WhseInvoiceChargeRules.total(null).toPlainString()).isEqualTo("0.00");
        assertThat(WhseInvoiceChargeRules.total(List.of(c("ORDER", null, "1", "1", "0.005"))).toPlainString()).isEqualTo("0.01");
    }

    @Test
    void noteOnlyWhenTheListDoesNotMatchTheFee() {
        List<WhseInvoiceChargeRules.Charge> list = List.of(c("ORDER", null, "1", "5", "5"), c("ORDER", null, "1", "2", "2"));
        assertThat(WhseInvoiceChargeRules.mismatchNote(list, n("7.00"))).isNull();
        assertThat(WhseInvoiceChargeRules.mismatchNote(list, n("7"))).isNull();
        String note = WhseInvoiceChargeRules.mismatchNote(list, n("9.50"));
        assertThat(note).isNotNull();
        assertThat(note.contains("7.00")).isTrue();
        assertThat(note.contains("9.50")).isTrue();
        assertThat(WhseInvoiceChargeRules.mismatchNote(list, null)).isNotNull();
    }

    @Test
    void theRulesStayPureAndThePdfAndControllerUseThem() throws Exception {
        String rules = strip(Files.readString(Path.of(ROOT + "application/internal/WhseInvoiceChargeRules.java")));
        assertThat(rules.contains("lowagie")).isFalse();
        assertThat(rules.contains("JdbcTemplate")).isFalse();
        assertThat(rules.contains("springframework")).isFalse();
        String pdf = strip(Files.readString(Path.of(ROOT + "application/internal/WhsePdfService.java")));
        assertThat(pdf.contains("WhseInvoiceChargeRules.rows(")).isTrue();
        assertThat(pdf.contains("WhseInvoiceChargeRules.mismatchNote(")).isTrue();
        assertThat(pdf.contains("if (activityCharges == null || activityCharges.isEmpty()) return null;")).isTrue();
        String ctl = strip(Files.readString(Path.of(ROOT + "api/WhseBillingController.java")));
        assertThat(ctl.contains("activityBilling.invoiceCharges(tenantId, id)")).isTrue();
    }
}
