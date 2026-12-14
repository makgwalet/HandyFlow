package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class ApprovalRulesTest {

    private static final LocalDateTime NOW = LocalDateTime.of(2026, 12, 14, 9, 0);

    @Test void aWaitingFutureBookingCanBeApprovedOrDeclined() {
        assertNull(ApprovalRules.problem("PENDING", NOW.plusHours(5), NOW, true));
        assertNull(ApprovalRules.problem("PENDING", NOW.plusHours(5), NOW, false));
    }

    @Test void onlyWaitingBookingsCanBeDecided() {
        for (String s : new String[]{"CONFIRMED", "CANCELLED", "COMPLETED", "NO_SHOW"}) {
            assertEquals("NOT_WAITING", ApprovalRules.problem(s, NOW.plusHours(5), NOW, true));
            assertEquals("NOT_WAITING", ApprovalRules.problem(s, NOW.plusHours(5), NOW, false));
        }
    }

    @Test void aPastBookingCannotBeApprovedButCanBeDeclined() {
        assertEquals("BOOKING_PAST", ApprovalRules.problem("PENDING", NOW.minusMinutes(1), NOW, true));
        assertNull(ApprovalRules.problem("PENDING", NOW.minusMinutes(1), NOW, false));
        assertNull(ApprovalRules.problem("PENDING", NOW, NOW, true));
    }

    @Test void everyProblemHasWords() {
        assertTrue(ApprovalRules.message("NOT_WAITING").contains("not waiting"));
        assertTrue(ApprovalRules.message("BOOKING_PAST").contains("passed"));
    }

    @Test void declineReasonIsReadableAndBounded() {
        assertEquals("Declined by the client", ApprovalRules.declineReason(null));
        assertEquals("Declined by the client", ApprovalRules.declineReason("   "));
        assertEquals("Declined by the client: We are closed", ApprovalRules.declineReason("  We are closed "));
        assertEquals("Declined by the client: ".length() + 400, ApprovalRules.declineReason("x".repeat(900)).length());
    }
}
