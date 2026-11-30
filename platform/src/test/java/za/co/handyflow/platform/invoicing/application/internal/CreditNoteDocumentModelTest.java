package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.identity.TenantDetails;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceStatus;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class CreditNoteDocumentModelTest {

    private static final String NB = " ";
    private static BigDecimal d(String s) { return new BigDecimal(s); }

    private static TenantDetails tenant(String vat) {
        return new TenantDetails(UUID.randomUUID(), "Mokoena Plumbing", "m", vat, null, null,
                Map.of("street", "1 Main Rd", "city", "Cape Town"), null, null, null, null, null, null, null, null);
    }

    private static final InvoiceFacts INVOICE = new InvoiceFacts(null, "INV-7", InvoiceStatus.ISSUED, null, null,
            d("100"), d("15"), d("115"), d("0"), d("0"), d("0"), d("115"), "Walk In Wendy", null, null, List.of());

    private static CreditNoteDocumentModel.Facts facts(boolean issued, String sub, String vat, String total) {
        return new CreditNoteDocumentModel.Facts("CN-1", issued, "Damaged goods", null, d(sub), d(vat), d(total));
    }

    @Test void issuedCreditNoteForAVendorShowsVatAndTheInvoiceItCorrects() {
        var m = CreditNoteDocumentModel.build(facts(true, "100.00", "15.00", "115.00"), INVOICE, tenant("4123456789"), null,
                LocalDate.of(2026, 11, 24), LocalDate.of(2026, 11, 23));
        assertEquals("CREDIT NOTE", m.heading());
        assertEquals("24 November 2026", m.dateText());
        assertEquals("INV-7 of 23 November 2026", m.invoiceRef());
        assertEquals(2, m.rows().size());
        assertEquals("R" + NB + "115.00", m.creditAmount());
        assertEquals("Walk In Wendy", m.customer().name());
        assertTrue(m.hasReason());
        assertFalse(m.hasDescription());
    }

    @Test void creditNoteAwaitingApprovalSaysSoAndHasNoDate() {
        var m = CreditNoteDocumentModel.build(facts(false, "100.00", "0.00", "100.00"), INVOICE, tenant(null), null, null, null);
        assertEquals("CREDIT NOTE (NOT YET ISSUED)", m.heading());
        assertEquals("Not yet issued", m.dateText());
        assertEquals("INV-7", m.invoiceRef());
        assertFalse(m.showVat());
        assertEquals(1, m.rows().size());
    }
}
