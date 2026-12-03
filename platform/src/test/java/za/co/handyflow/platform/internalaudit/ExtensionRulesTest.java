package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.ExtensionRules;

import java.time.LocalDate;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ExtensionRulesTest {
    final LocalDate today = LocalDate.of(2026, 12, 3), due = LocalDate.of(2026, 12, 10);
    final String reason = "Supplier delivery slipped to January";
    final UUID owner = UUID.randomUUID(), requester = UUID.randomUUID(), other = UUID.randomUUID();

    @Test void aValidRequestPasses() {
        assertNull(ExtensionRules.requestProblem("OPEN", due, LocalDate.of(2027, 1, 15), reason, today));
    }

    @Test void onlyAnOpenActionCanBeExtended() {
        for (String s : new String[]{"COMPLETED", "VALIDATED", "CANCELLED"})
            assertNotNull(ExtensionRules.requestProblem(s, due, LocalDate.of(2027, 1, 15), reason, today));
    }

    @Test void theNewDateMustBeLaterThanTheCurrentOneAndInTheFuture() {
        assertNotNull(ExtensionRules.requestProblem("OPEN", due, due, reason, today));
        assertNotNull(ExtensionRules.requestProblem("OPEN", due, due.minusDays(1), reason, today));
        assertNotNull(ExtensionRules.requestProblem("OPEN", due, null, reason, today));
        // an overdue action cannot be "extended" to a date that has already passed
        LocalDate overdue = LocalDate.of(2026, 11, 1);
        assertNotNull(ExtensionRules.requestProblem("OPEN", overdue, LocalDate.of(2026, 11, 20), reason, today));
        assertNull(ExtensionRules.requestProblem("OPEN", overdue, LocalDate.of(2026, 12, 20), reason, today));
    }

    @Test void theReasonIsTenToFiveHundredCharacters() {
        LocalDate d = LocalDate.of(2027, 1, 15);
        assertNotNull(ExtensionRules.requestProblem("OPEN", due, d, null, today));
        assertNotNull(ExtensionRules.requestProblem("OPEN", due, d, "short", today));
        assertNotNull(ExtensionRules.requestProblem("OPEN", due, d, "x".repeat(501), today));
        assertNull(ExtensionRules.requestProblem("OPEN", due, d, "x".repeat(500), today));
    }

    @Test void theThirdExtensionNeedsTheHeadOfAudit() {
        assertFalse(ExtensionRules.requiresHeadOfAudit(0));
        assertFalse(ExtensionRules.requiresHeadOfAudit(1));
        assertTrue(ExtensionRules.requiresHeadOfAudit(2));
        assertTrue(ExtensionRules.requiresHeadOfAudit(5));
    }

    @Test void someoneIndependentMayApprove() {
        var d = ExtensionRules.approval(requester, owner, other, false, false, null);
        assertTrue(d.allowed()); assertFalse(d.waived());
    }

    @Test void theRequesterAndTheOwnerCannotApproveTheirOwn() {
        for (UUID u : new UUID[]{requester, owner}) {
            var d = ExtensionRules.approval(requester, owner, u, false, false, "Approving my own request now");
            assertFalse(d.allowed());
            assertEquals(ExtensionRules.SEPARATION_CODE, d.code());
        }
    }

    @Test void anAdministratorCanWaiveWithAReason() {
        var none = ExtensionRules.approval(requester, owner, requester, true, false, null);
        assertFalse(none.allowed());
        var shortNote = ExtensionRules.approval(requester, owner, requester, true, false, "short");
        assertFalse(shortNote.allowed());
        var ok = ExtensionRules.approval(requester, owner, requester, true, false, "One-person audit team, no second approver");
        assertTrue(ok.allowed()); assertTrue(ok.waived());
    }

    @Test void aLaterExtensionNeedsAnAdministratorEvenWhenIndependent() {
        var d = ExtensionRules.approval(requester, owner, other, false, true, null);
        assertFalse(d.allowed());
        assertEquals(ExtensionRules.HEAD_CODE, d.code());
        var admin = ExtensionRules.approval(requester, owner, other, true, true, null);
        assertTrue(admin.allowed()); assertFalse(admin.waived());
    }

    @Test void rejectingNeedsAReason() {
        assertNotNull(ExtensionRules.rejectProblem(null));
        assertNotNull(ExtensionRules.rejectProblem("no"));
        assertNull(ExtensionRules.rejectProblem("The date is past the audit committee meeting."));
    }

    @Test void onlyTheOwnerOrAManagerMayAsk() {
        assertTrue(ExtensionRules.mayRequest(owner, owner, false));
        assertTrue(ExtensionRules.mayRequest(other, owner, true));
        assertFalse(ExtensionRules.mayRequest(other, owner, false));
        assertFalse(ExtensionRules.mayRequest(null, null, false));
    }
}
