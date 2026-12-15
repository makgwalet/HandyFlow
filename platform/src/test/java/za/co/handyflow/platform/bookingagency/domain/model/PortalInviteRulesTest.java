package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;

class PortalInviteRulesTest {
    private final Instant now = Instant.parse("2026-12-14T10:00:00Z");

    @Test
    void a_pending_invite_is_waiting_until_it_runs_out_then_expired() {
        assertEquals("WAITING", PortalInviteRules.state("PENDING", now.plusSeconds(60), now));
        assertEquals("EXPIRED", PortalInviteRules.state("PENDING", now, now));
        assertEquals("EXPIRED", PortalInviteRules.state("PENDING", now.minusSeconds(1), now));
        assertEquals("EXPIRED", PortalInviteRules.state("PENDING", null, now));
    }

    @Test
    void joined_and_removed_do_not_depend_on_the_clock() {
        assertEquals("ACTIVE", PortalInviteRules.state("ACTIVE", null, now));
        assertEquals("REMOVED", PortalInviteRules.state("REVOKED", now.plusSeconds(999), now));
        assertEquals("REMOVED", PortalInviteRules.state("anything else", null, now));
    }

    @Test
    void only_someone_who_has_not_joined_can_be_sent_a_new_link() {
        assertTrue(PortalInviteRules.canResend("WAITING"));
        assertTrue(PortalInviteRules.canResend("EXPIRED"));
        assertFalse(PortalInviteRules.canResend("ACTIVE"));
        assertFalse(PortalInviteRules.canResend("REMOVED"));
    }

    @Test
    void anyone_not_already_removed_can_be_removed() {
        assertTrue(PortalInviteRules.canRemove("WAITING"));
        assertTrue(PortalInviteRules.canRemove("EXPIRED"));
        assertTrue(PortalInviteRules.canRemove("ACTIVE"));
        assertFalse(PortalInviteRules.canRemove("REMOVED"));
    }

    @Test
    void emails_are_trimmed_and_lower_cased() {
        assertEquals("a@b.co.za", PortalInviteRules.cleanEmail("  A@B.co.za "));
        assertEquals("", PortalInviteRules.cleanEmail(null));
    }
}
