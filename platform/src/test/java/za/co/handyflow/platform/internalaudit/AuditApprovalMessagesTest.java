package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages;
import za.co.handyflow.platform.internalaudit.application.internal.AuditApprovalMessages.Kind;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AuditApprovalMessagesTest {
    @Test
    void anApproverIsToldWhatWaitsAndWhy() {
        var t = AuditApprovalMessages.requested(Kind.EXTENSION, "Move the due date to 2027-02-01", "Vendor delay");
        assertEquals("Due-date extension waiting for your approval", t.title());
        assertEquals("Move the due date to 2027-02-01. Reason: Vendor delay", t.message());
        assertEquals("Move it", AuditApprovalMessages.requested(Kind.PLAN_CHANGE, "Move it", " ").message());
    }

    @Test
    void theRequesterIsToldTheOutcomeAndAnyNote() {
        assertEquals("Risk acceptance approved", AuditApprovalMessages.decided(Kind.RISK_ACCEPTANCE, "x", true, null).title());
        var no = AuditApprovalMessages.decided(Kind.RISK_RATING, "Payroll: HIGH to LOW", false, "Not supported by the testing");
        assertEquals("Risk rating change rejected", no.title());
        assertEquals("Payroll: HIGH to LOW. Note: Not supported by the testing", no.message());
    }

    @Test
    void longTextIsClipped() {
        var t = AuditApprovalMessages.requested(Kind.EXTENSION, "s".repeat(400), "r".repeat(400));
        assertTrue(t.message().length() < 420);
        assertTrue(t.message().contains("…"));
    }

    @Test
    void nobodyIsAlertedAboutTheirOwnActionAndEachIsAlertedOnce() {
        UUID a = UUID.randomUUID(), b = UUID.randomUUID(), c = UUID.randomUUID();
        assertEquals(List.of(b, c), AuditApprovalMessages.without(java.util.Arrays.asList(a, b, null, c, b), a));
        assertEquals(List.of(a, b), AuditApprovalMessages.without(List.of(a, b), null));
    }
}
