package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.notifications.application.Recipient;

import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class ContractNoticeRulesTest {
    private static Recipient r(String name, String email) { return new Recipient(UUID.randomUUID(), name, email, null); }

    @Test
    void creatorIsToldAndAdminsAreNotBotheredWhenCreatorIsReachable() {
        List<Recipient> got = ContractNoticeRules.pick(List.of(r("Creator", "c@acme.co.za")), () -> { throw new AssertionError("admins must not be asked"); });
        assertEquals(1, got.size());
        assertEquals("c@acme.co.za", got.get(0).email());
    }

    @Test
    void adminsAreToldWhenTheCreatorCannotBeReached() {
        assertEquals(2, ContractNoticeRules.pick(List.of(), () -> List.of(r("A", "a@acme.co.za"), r("B", "b@acme.co.za"))).size());
        assertEquals(1, ContractNoticeRules.pick(List.of(r("No mail", " ")), () -> List.of(r("A", "a@acme.co.za"))).size());
        assertEquals(1, ContractNoticeRules.pick(null, () -> List.of(r("A", "a@acme.co.za"))).size());
    }

    @Test
    void sameAddressIsNotToldTwiceAndNobodyMeansNobody() {
        assertEquals(1, ContractNoticeRules.pick(List.of(), () -> List.of(r("A", "a@acme.co.za"), r("A2", "A@acme.co.za"))).size());
        assertTrue(ContractNoticeRules.pick(List.of(), List::of).isEmpty());
    }
}
