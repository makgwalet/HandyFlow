package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.crm.CustomerSummary;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceDocumentModelTest {

    private static final String NB = " ";
    private static final LocalDate ISSUED = LocalDate.of(2026, 11, 23);
    private static final LocalDate DUE = LocalDate.of(2026, 12, 23);

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static TenantDetails tenant(String vat, String bank, String terms) {
        return new TenantDetails(UUID.randomUUID(), "Mokoena Plumbing (Pty) Ltd", "mokoena", vat,
                "011 555 0142", "accounts@mokoena.example",
                Map.of("street", "14 Jan Smuts Ave", "suburb", "Rosebank", "city", "Johannesburg", "postalCode", "2196"),
                null, bank, "62812345678", "250655", terms, null, null, null);
    }

    private static CustomerSummary customer(String tax) {
        return new CustomerSummary(UUID.randomUUID(), "Thandeka Properties CC", "ap@thandeka.example", null, tax,
                Map.of("street", "22 Long Street", "city", "Cape Town", "postalCode", "8001"), null, null);
    }

    private static InvoiceFacts.Item item(String desc, String qty, String price, String rate, String total, String vat) {
        return new InvoiceFacts.Item(desc, "each", d(qty), d(price), d(rate), d(total), d(vat));
    }

    private static InvoiceFacts facts(InvoiceStatus st, List<InvoiceFacts.Item> items, String sub, String vat, String total,
                                      String paid, String credited, String off, String balance) {
        return new InvoiceFacts(UUID.randomUUID(), "MKP-INV-00142", st, "Geyser replacement", "Thank you.",
                d(sub), d(vat), d(total), d(paid), d(credited), d(off), d(balance), null, null, null, items);
    }

    private static final List<InvoiceFacts.Item> MIXED = List.of(
            item("Geyser", "2", "8950.00", "15", "17900.00", "2685.00"),
            item("Water connection fee", "1", "3500.00", "0", "3500.00", "0.00"));

    @Test void vendorWithMixedRatesShowsOneVatRowPerRate() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00"),
                tenant("4123456789", "FNB", null), customer("4987654321"), ISSUED, DUE);
        assertEquals("TAX INVOICE", m.heading());
        assertTrue(m.showVat());
        assertEquals("Subtotal (excl. VAT)", m.totalRows().get(0).label());
        assertEquals(3, m.totalRows().size());
        assertEquals("VAT 0% on R" + NB + "3" + NB + "500.00", m.totalRows().get(1).label());
        assertEquals("VAT 15% on R" + NB + "17" + NB + "900.00", m.totalRows().get(2).label());
        assertEquals("R" + NB + "2" + NB + "685.00", m.totalRows().get(2).value());
    }

    @Test void nonVendorWithNoVatShowsNoVatAtAll() {
        var items = List.of(item("Labour", "1", "500.00", "0", "500.00", "0.00"));
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.ISSUED, items, "500.00", "0.00", "500.00", "0", "0", "0", "500.00"),
                tenant(null, null, null), customer(null), ISSUED, DUE);
        assertEquals("INVOICE", m.heading());
        assertFalse(m.showVat());
        assertEquals(1, m.totalRows().size());
        assertEquals("Subtotal", m.totalRows().get(0).label());
    }

    @Test void draftIsNotCalledATaxInvoiceAndNeverPrintsAStatusWord() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.DRAFT, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00"),
                tenant("4123456789", null, null), customer(null), ISSUED, DUE);
        assertEquals("DRAFT INVOICE", m.heading());
        assertFalse(m.toString().contains("OVERDUE"));
    }

    @Test void missingDueDateSaysOnReceiptInsteadOfInventingOne() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00"),
                tenant("4123456789", null, null), customer(null), ISSUED, null);
        assertEquals("On receipt", m.dueText());
        assertEquals("Amount due on receipt", m.dueLabel());
    }

    @Test void dueLabelNamesTheDateAndBalanceIsWhatIsStillOwed() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.PARTIALLY_PAID, MIXED, "21400.00", "2685.00", "24085.00", "5000.00", "0", "0", "19085.00"),
                tenant("4123456789", null, null), customer(null), ISSUED, DUE);
        assertEquals("Amount due by 23 Dec 2026", m.dueLabel());
        assertEquals("R" + NB + "19" + NB + "085.00", m.dueAmount());
        assertEquals(1, m.adjustmentRows().size());
        assertEquals("Paid", m.adjustmentRows().get(0).label());
        assertEquals("− R" + NB + "5" + NB + "000.00", m.adjustmentRows().get(0).value());
    }

    @Test void creditNotesAndWriteOffsAreListedAndFullySettledSaysPaidInFull() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.PAID, MIXED, "21400.00", "2685.00", "24085.00", "20000.00", "2000.00", "2085.00", "0"),
                tenant("4123456789", null, null), customer(null), ISSUED, DUE);
        assertEquals(List.of("Paid", "Credit notes", "Written off"),
                m.adjustmentRows().stream().map(r -> r.label()).toList());
        assertEquals("Paid in full", m.dueLabel());
    }

    @Test void bankDetailsAppearOnlyWhenTheTenantHasABankAndReferenceIsTheInvoiceNumber() {
        var f = facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00");
        assertFalse(InvoiceDocumentModel.build(f, tenant("4123456789", null, null), customer(null), ISSUED, DUE).hasBank());
        var m = InvoiceDocumentModel.build(f, tenant("4123456789", "FNB", null), customer(null), ISSUED, DUE);
        assertTrue(m.hasBank());
        assertEquals("MKP-INV-00142", m.bankRows().get(m.bankRows().size() - 1).value());
    }

    @Test void termsAreTheTenantsOwnWordsOrAbsent() {
        var f = facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00");
        assertFalse(InvoiceDocumentModel.build(f, tenant("4123456789", "FNB", null), customer(null), ISSUED, DUE).hasTerms());
        assertFalse(InvoiceDocumentModel.build(f, tenant("4123456789", "FNB", "  "), customer(null), ISSUED, DUE).hasTerms());
        assertEquals("Net 30.", InvoiceDocumentModel.build(f, tenant("4123456789", "FNB", "Net 30."), customer(null), ISSUED, DUE).terms());
    }

    @Test void customerTaxNumberIsOnlyCalledVatWhenItLooksLikeOne() {
        var f = facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00");
        assertEquals("VAT No. 4987654321", InvoiceDocumentModel.build(f, tenant(null, null, null), customer("4987654321"), ISSUED, DUE).customer().taxLine());
        assertEquals("Tax No. 9876543210", InvoiceDocumentModel.build(f, tenant(null, null, null), customer("9876543210"), ISSUED, DUE).customer().taxLine());
        assertFalse(InvoiceDocumentModel.build(f, tenant(null, null, null), customer(null), ISSUED, DUE).customer().hasTaxLine());
    }

    @Test void walkInCustomerUsesTheNameAndContactOnTheInvoice() {
        var f = new InvoiceFacts(null, "MKP-INV-1", InvoiceStatus.ISSUED, null, null, d("100"), d("0"), d("100"),
                d("0"), d("0"), d("0"), d("100"), "Walk In Wendy", "wendy@example.com", "082 000 0000", List.of());
        var m = InvoiceDocumentModel.build(f, tenant(null, null, null), null, ISSUED, DUE);
        assertEquals("Walk In Wendy", m.customer().name());
        assertEquals(List.of("wendy@example.com", "082 000 0000"), m.customer().lines());
        assertFalse(m.hasTitle());
        assertFalse(m.hasNotes());
    }

    @Test void supplierAndFooterCarryTheLegalIdentity() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00"),
                tenant("4123456789", null, null), customer(null), ISSUED, DUE);
        assertEquals("VAT No. 4123456789", m.supplier().taxLine());
        assertEquals("14 Jan Smuts Ave, Rosebank, Johannesburg, 2196", m.supplier().lines().get(0));
        assertEquals("Mokoena Plumbing (Pty) Ltd · VAT 4123456789 · 14 Jan Smuts Ave, Rosebank, Johannesburg, 2196", m.footerLine());
        assertTrue(m.hasTitle());
        assertTrue(m.hasNotes());
    }

    @Test void lineFiguresAreFormattedForPrint() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00"),
                tenant("4123456789", null, null), customer(null), ISSUED, DUE);
        var l = m.lines().get(0);
        assertEquals("2", l.qty());
        assertEquals("8" + NB + "950.00", l.unitPrice());
        assertEquals("15%", l.vat());
        assertEquals("17" + NB + "900.00", l.amount());
    }

    @Test void voidedInvoiceIsMarkedVoidAndIsNoLongerATaxInvoice() {
        var m = InvoiceDocumentModel.build(
                facts(InvoiceStatus.CANCELLED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00"),
                tenant("4123456789", "FNB", null), customer(null), ISSUED, DUE);
        assertEquals("VOID INVOICE", m.heading());
        assertEquals("Voided", m.dueLabel());
    }

    private static InvoiceFacts withReference(InvoiceFacts f, String ref) {
        return new InvoiceFacts(f.customerId(), f.number(), f.status(), f.title(), f.notes(), f.subtotal(), f.vatTotal(), f.total(), f.amountPaid(),
                f.creditedAmount(), f.writtenOffAmount(), f.balanceDue(), f.walkinName(), f.walkinEmail(), f.walkinPhone(), f.items(), ref);
    }

    @Test void theCustomersReferenceIsPrintedWhenGiven() {
        var base = facts(InvoiceStatus.ISSUED, MIXED, "21400.00", "2685.00", "24085.00", "0", "0", "0", "24085.00");
        var with = InvoiceDocumentModel.build(withReference(base, "PO 4500123"), tenant("4123456789", "FNB", null), customer(null), ISSUED, DUE);
        assertTrue(with.hasCustomerReference());
        assertEquals("PO 4500123", with.customerReference());
        var without = InvoiceDocumentModel.build(base, tenant("4123456789", "FNB", null), customer(null), ISSUED, DUE);
        assertFalse(without.hasCustomerReference());
        assertFalse(InvoiceDocumentModel.build(withReference(base, "  "), tenant("4123456789", "FNB", null), customer(null), ISSUED, DUE).hasCustomerReference());
    }
}
