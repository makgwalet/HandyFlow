package za.co.handyflow.platform.property.application.document;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Landlord;
import za.co.handyflow.platform.property.application.document.PropertyDocBuilder.Lessee;
import za.co.handyflow.platform.property.dto.LedgerDtos.TxRow;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class PropertyDocBuilderTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final Landlord L = new Landlord("Sunrise", "Sunrise Holdings (Pty) Ltd", List.of("1 Main Rd"), "4123456789", "FNB", null, "6280", "250655", "Call us");
    private static final Lessee T = new Lessee("Thandi", "Sunrise / 1A", "A1B2C3", List.of("Unit 1A"));
    private static final Instant NOW = Instant.parse("2026-12-19T10:00:00Z");

    private static TxRow charge(String date, String due, String amt, String owing, String running) {
        return new TxRow(UUID.randomUUID(), "CHARGE", "RENT", LocalDate.parse(date), LocalDate.parse(due), "Rent", null, null, d(amt), d("0"), d(amt), d("0"), owing == null ? null : d(owing), false, null, "TI-1", d(running));
    }
    private static TxRow receipt(String date, String amt, String running) {
        return new TxRow(UUID.randomUUID(), "RECEIPT", null, LocalDate.parse(date), null, "Payment", "EFT", "EFT", d(amt), d("0"), d(amt), d(amt), null, false, null, null, d(running));
    }

    @Test
    void statement_adds_up_and_ages_open_charges() {
        List<TxRow> ledger = List.of(
                charge("2026-10-01", "2026-10-01", "1000.00", "0.00", "1000.00"),
                receipt("2026-10-05", "1000.00", "0.00"),
                charge("2026-11-01", "2026-11-01", "1000.00", "1000.00", "1000.00"),
                charge("2026-12-01", "2026-12-01", "1000.00", "1000.00", "2000.00"));
        var s = PropertyDocBuilder.statement(L, T, ledger, LocalDate.of(2026, 11, 1), LocalDate.of(2026, 12, 19), 0, LocalDate.of(2026, 12, 19), d("500.00"), d("0"), NOW);
        assertEquals("R0.00", s.opening());
        assertEquals("R2,000.00", s.charges());
        assertEquals("R2,000.00", s.dueAmount());
        assertEquals(3, s.rows().size());                       // brought forward + two charges
        assertEquals("R1,000.00", s.ageing().get(2).amount());  // 31-60 days: Nov rent
        assertEquals("R1,000.00", s.ageing().get(1).amount());  // 1-30: Dec rent
        assertEquals("Deposit held for you: R500.00", s.depositLine());
        assertEquals("Amount due now", s.dueLabel());
    }

    @Test
    void credit_is_taken_off_what_is_due() {
        List<TxRow> ledger = List.of(charge("2026-12-01", "2027-01-01", "1000.00", "1000.00", "1000.00"));
        var s = PropertyDocBuilder.statement(L, T, ledger, LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 19), 0, LocalDate.of(2026, 12, 19), null, d("400.00"), NOW);
        assertEquals("R600.00", s.dueAmount());
        assertEquals("Amount due by 1 Jan 2027", s.dueLabel());
        assertNull(s.depositLine());
    }

    @Test
    void invoice_is_a_tax_invoice_only_with_vat_and_a_vat_number() {
        TxRow c = new TxRow(UUID.randomUUID(), "CHARGE", "RENT", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), "Rent", null, null, d("1000.00"), d("150.00"), d("1150.00"), d("0"), d("1150.00"), false, null, "TI-2026-00001", d("1150.00"));
        assertEquals("Tax invoice", PropertyDocBuilder.invoice(L, T, null, c, "Dec 2026", "86 m2", NOW).head().kind());
        Landlord noVat = new Landlord("Sunrise", null, List.of(), null, null, null, null, null, null);
        assertEquals("Invoice", PropertyDocBuilder.invoice(noVat, T, null, c, "Dec 2026", null, NOW).head().kind());
        TxRow exempt = new TxRow(UUID.randomUUID(), "CHARGE", "RENT", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 1), "Rent", null, null, d("1000.00"), d("0.00"), d("1000.00"), d("0"), d("1000.00"), false, null, null, d("1000.00"));
        assertEquals("Invoice", PropertyDocBuilder.invoice(L, T, null, exempt, "Dec 2026", null, NOW).head().kind());
    }

    @Test
    void fingerprint_changes_when_content_changes() {
        assertNotNull(PropertyDocBuilder.fingerprintOf("a"));
        assertEquals(PropertyDocBuilder.fingerprintOf("a"), PropertyDocBuilder.fingerprintOf("a"));
        assertTrue(!PropertyDocBuilder.fingerprintOf("a").equals(PropertyDocBuilder.fingerprintOf("b")));
    }
}
