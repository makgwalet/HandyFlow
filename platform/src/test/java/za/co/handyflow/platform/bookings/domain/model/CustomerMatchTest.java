package za.co.handyflow.platform.bookings.domain.model;

import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;
import za.co.handyflow.platform.bookings.domain.model.CustomerMatch.*;

class CustomerMatchTest {
    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void noCustomerMeansNoLink() {
        assertEquals(Kind.NONE, CustomerMatch.decide(List.of()).kind());
        assertEquals(Kind.NONE, CustomerMatch.decide(null).kind());
    }
    @Test void oneCustomerIsLinked() {
        var r = CustomerMatch.decide(List.of(new Candidate(A, false)));
        assertEquals(Kind.LINK, r.kind());
        assertEquals(A, r.customerId());
    }
    @Test void blockedIsRefused() {
        var r = CustomerMatch.decide(List.of(new Candidate(A, true)));
        assertEquals(Kind.BLOCKED, r.kind());
        assertNull(r.customerId());
    }
    @Test void oneBlockedAmongSeveralStillRefuses() {
        assertEquals(Kind.BLOCKED, CustomerMatch.decide(List.of(new Candidate(A, false), new Candidate(B, true))).kind());
    }
    @Test void twoCustomersAreNotGuessed() {
        var r = CustomerMatch.decide(List.of(new Candidate(A, false), new Candidate(B, false)));
        assertEquals(Kind.AMBIGUOUS, r.kind());
        assertNull(r.customerId());
    }
    @Test void refusalDoesNotSayBlocked() {
        assertFalse(CustomerMatch.REFUSAL.toLowerCase().contains("block"));
    }
}
