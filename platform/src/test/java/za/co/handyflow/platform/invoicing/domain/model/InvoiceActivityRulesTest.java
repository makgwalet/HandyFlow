package za.co.handyflow.platform.invoicing.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.domain.model.InvoiceActivityRules.Event;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class InvoiceActivityRulesTest {
    private static final Instant T1 = Instant.parse("2026-11-01T08:00:00Z"), T2 = Instant.parse("2026-11-02T08:00:00Z"),
            T3 = Instant.parse("2026-11-03T08:00:00Z");

    @Test void aMissingDateMeansNoEvent() {
        assertNull(InvoiceActivityRules.issued(null));
        assertNull(InvoiceActivityRules.payment(null, BigDecimal.ONE, "R1", null));
        assertNull(InvoiceActivityRules.email(null, "SENT", "a@b.co", "s", null));
    }

    @Test void mergeDropsNullsAndPutsNewestFirst() {
        List<Event> out = InvoiceActivityRules.merge(
                Arrays.asList(InvoiceActivityRules.created(T1), null),
                Arrays.asList(InvoiceActivityRules.voided(T3)),
                null,
                List.of(InvoiceActivityRules.issued(T2)));
        assertEquals(3, out.size());
        assertEquals("VOIDED", out.get(0).kind());
        assertEquals("ISSUED", out.get(1).kind());
        assertEquals("CREATED", out.get(2).kind());
    }

    @Test void aFailedEmailShowsTheReasonAndWarns() {
        Event e = InvoiceActivityRules.email(T1, "FAILED", "a@b.co", "Invoice 1", "mailbox full");
        assertEquals("EMAIL_FAILED", e.kind());
        assertEquals("mailbox full", e.detail());
        assertEquals("warn", e.tone());
        assertEquals("Invoice 1", InvoiceActivityRules.email(T1, "ERROR", "a@b.co", "Invoice 1", " ").detail());
    }

    @Test void sentAndQueuedEmailsAreToldApart() {
        assertEquals("EMAIL", InvoiceActivityRules.email(T1, "SENT", "a@b.co", "s", null).kind());
        assertEquals("EMAIL_QUEUED", InvoiceActivityRules.email(T1, "PENDING", "a@b.co", "s", null).kind());
    }

    @Test void aPaymentNamesTheReceiptAndMethod() {
        Event e = InvoiceActivityRules.payment(T1, new BigDecimal("500.00"), "RC-0007", "BANK_TRANSFER");
        assertEquals("RC-0007 · bank transfer", e.detail());
        assertEquals("good", e.tone());
        assertEquals("RC-0007", InvoiceActivityRules.payment(T1, BigDecimal.ONE, "RC-0007", null).detail());
        assertNull(InvoiceActivityRules.payment(T1, BigDecimal.ONE, null, "").detail());
    }

    @Test void creditNoteWordingFollowsItsStatus() {
        assertTrue(InvoiceActivityRules.creditNote(T1, "PENDING_APPROVAL", "CN-1", BigDecimal.TEN, "r").title().contains("waiting for approval"));
        assertTrue(InvoiceActivityRules.creditNote(T1, "REJECTED", "CN-1", BigDecimal.TEN, "r").title().contains("rejected"));
        assertEquals("Credit note CN-1", InvoiceActivityRules.creditNote(T1, "ISSUED", "CN-1", BigDecimal.TEN, "r").title());
    }

    @Test void writeOffStatesAndUnknownStatus() {
        assertEquals("Written off as bad debt", InvoiceActivityRules.writeOff(T1, "APPROVED", BigDecimal.TEN, "x").title());
        assertEquals("Write-off requested", InvoiceActivityRules.writeOff(T1, "REQUESTED", BigDecimal.TEN, "x").title());
        assertEquals("Write-off reversed", InvoiceActivityRules.writeOff(T1, "REVERSED", BigDecimal.TEN, "x").title());
        assertNull(InvoiceActivityRules.writeOff(T1, "MYSTERY", BigDecimal.TEN, "x"));
    }
}
