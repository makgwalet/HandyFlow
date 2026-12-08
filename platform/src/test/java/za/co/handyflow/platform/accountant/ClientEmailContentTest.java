package za.co.handyflow.platform.accountant;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accountant.application.internal.ClientEmailContent;
import za.co.handyflow.platform.shared.email.CustomerEmail.Content;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class ClientEmailContentTest {
    @Test void moneyIsSouthAfrican() {
        assertEquals("R 12 500.00", ClientEmailContent.money(new BigDecimal("12500")));
        assertEquals("R 0.50", ClientEmailContent.money(new BigDecimal("0.5")));
        assertEquals("R 1 234 567.89", ClientEmailContent.money(new BigDecimal("1234567.891")));
        assertEquals("R 999.00", ClientEmailContent.money(new BigDecimal("999")));
    }

    @Test void datesAreReadable() {
        assertEquals("8 Dec 2026", ClientEmailContent.date(LocalDate.of(2026, 12, 8)));
        assertEquals("", ClientEmailContent.date(null));
    }

    @Test void feeNoteOnlyClaimsAnAttachmentWhenThereIsOne() {
        Content with = ClientEmailContent.feeNote("Acme", "TI-000042", "Tax invoice", new BigDecimal("1150"), LocalDate.of(2026, 12, 31), true);
        Content without = ClientEmailContent.feeNote("Acme", "TI-000042", "Tax invoice", new BigDecimal("1150"), LocalDate.of(2026, 12, 31), false);
        assertTrue(with.paragraphs().get(0).contains("is attached"));
        assertFalse(without.paragraphs().get(0).contains("is attached"));
        assertEquals("R 1 150.00", with.facts().get(1).value());
        assertEquals("31 Dec 2026", with.facts().get(2).value());
    }

    @Test void deadlineReminderSaysWhenAndWhatInPlainWords() {
        Content c = ClientEmailContent.deadlineReminder("Acme", "VAT201", LocalDate.of(2026, 12, 31), 7);
        assertTrue(c.heading().contains("VAT return"));
        assertTrue(c.paragraphs().get(0).contains("in 7 days"));
        assertTrue(ClientEmailContent.deadlineReminder("Acme", "EMP201", LocalDate.of(2026, 12, 7), 1).paragraphs().get(0).contains("tomorrow"));
    }

    @Test void documentRequestListsItems() {
        Content c = ClientEmailContent.documentRequest("Acme", "Firm", "Year-end pack", List.of("Bank statements", "Payroll"), LocalDate.of(2027, 1, 15));
        assertTrue(c.paragraphs().get(0).contains("15 Jan 2027"));
        assertTrue(c.paragraphs().contains("• Bank statements"));
    }

    @Test void pdfNamesAreSafeFileNames() {
        assertEquals("TI-000042 Acme Pty Ltd.pdf", ClientEmailContent.pdfName("TI-000042", "Acme Pty Ltd"));
        assertEquals("FN-1 AB.pdf", ClientEmailContent.pdfName("FN-1", "A/B\"<>"));
    }

    @Test void resetEmailNamesTheFirmOnlyWhenThereIsOne() {
        Content one = ClientEmailContent.passwordReset("Thandi Dlamini", "Naidoo & Co", "https://x/reset?token=a", 15);
        assertTrue(one.paragraphs().get(0).contains("Naidoo & Co client portal password"));
        assertTrue(one.callout().text().contains("15 minutes"));
        Content neutral = ClientEmailContent.passwordReset(null, null, "https://x/reset?token=a", 15);
        assertEquals("Dear there,", neutral.greeting());
        assertTrue(neutral.paragraphs().get(0).contains("your client portal password"));
    }

    @Test void singleFirmIsNullForNoneOrSeveral() {
        java.util.UUID a = java.util.UUID.randomUUID(), b = java.util.UUID.randomUUID();
        assertEquals(a, ClientEmailContent.singleFirm(List.of(a, a)));
        assertNull(ClientEmailContent.singleFirm(List.of(a, b)));
        assertNull(ClientEmailContent.singleFirm(List.of()));
        assertNull(ClientEmailContent.singleFirm(null));
    }
}
