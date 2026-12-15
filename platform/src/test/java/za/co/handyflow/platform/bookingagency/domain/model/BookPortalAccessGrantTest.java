package za.co.handyflow.platform.bookingagency.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class BookPortalAccessGrantTest {
    @Test
    void a_new_link_gives_a_new_key_and_seven_more_days() {
        BookPortalAccessGrant g = BookPortalAccessGrant.createInvite(java.util.UUID.randomUUID(), java.util.UUID.randomUUID(), "x@y.co", null);
        String first = g.getInviteToken();
        g.renewInvite();
        assertTrue(!first.equals(g.getInviteToken()), "key must change");
        assertTrue(g.isInviteValid());
        g.revoke(null);
        assertNull(g.getInviteToken());
        assertThrows(IllegalStateException.class, g::renewInvite);
    }
}
