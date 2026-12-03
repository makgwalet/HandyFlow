package za.co.handyflow.platform.accountant.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class ClientLinkRulesTest {
    UUID entity = UUID.randomUUID(), holder = UUID.randomUUID(), third = UUID.randomUUID();
    static BigDecimal p(String s) { return new BigDecimal(s); }
    static List<ClientLinkRules.Existing> none() { return List.of(); }

    @Test void aShareholderNeedsAPercentageAndADirectorMustNotHaveOne() {
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", null, none(), Map.of()));
        assertNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("40"), none(), Map.of()));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "DIRECTOR", p("10"), none(), Map.of()));
        assertNull(ClientLinkRules.problem(entity, null, "Sipho Dlamini", "DIRECTOR", null, none(), Map.of()));
    }

    @Test void percentageMustBeAboveZeroAndAtMostOneHundred() {
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("0"), none(), Map.of()));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("100.01"), none(), Map.of()));
        assertNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("100"), none(), Map.of()));
    }

    @Test void holdingsCannotAddUpToMoreThanOneHundredPercent() {
        var existing = List.of(new ClientLinkRules.Existing(third, null, "SHAREHOLDER", p("70")));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("40"), existing, Map.of()));
        assertNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("30"), existing, Map.of()));
        assertEquals(p("30"), ClientLinkRules.unallocated("SHAREHOLDER", existing));
        assertEquals(0, ClientLinkRules.unallocated("SHAREHOLDER", List.of(new ClientLinkRules.Existing(third, null, "SHAREHOLDER", p("120")))).signum());
    }

    @Test void exactlyOneOfClientOrNameIsRequired() {
        assertNotNull(ClientLinkRules.problem(entity, null, null, "DIRECTOR", null, none(), Map.of()));
        assertNotNull(ClientLinkRules.problem(entity, holder, "Sipho", "DIRECTOR", null, none(), Map.of()));
    }

    @Test void aClientCannotBeLinkedToItselfOrWithAnUnknownKind() {
        assertNotNull(ClientLinkRules.problem(entity, entity, null, "SHAREHOLDER", p("10"), none(), Map.of()));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "BOSS", null, none(), Map.of()));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, null, null, none(), Map.of()));
    }

    @Test void theSameLinkCannotBeAddedTwiceIgnoringNameCase() {
        var byClient = List.of(new ClientLinkRules.Existing(holder, null, "DIRECTOR", null));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "DIRECTOR", null, byClient, Map.of()));
        var byName = List.of(new ClientLinkRules.Existing(null, "Sipho Dlamini", "DIRECTOR", null));
        assertNotNull(ClientLinkRules.problem(entity, null, " sipho dlamini ", "DIRECTOR", null, byName, Map.of()));
        assertNull(ClientLinkRules.problem(entity, null, "Sipho Dlamini", "TRUSTEE", null, byName, Map.of()));
    }

    @Test void clientsCannotOwnEachOtherDirectlyOrThroughOthers() {
        // entity already owns third, third already owns holder. Making holder own entity closes a loop.
        Map<UUID, Set<UUID>> owns = Map.of(entity, Set.of(third), third, Set.of(holder));
        assertNotNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("10"), none(), owns));
        // no loop when the chain does not reach back
        assertNull(ClientLinkRules.problem(entity, holder, null, "SHAREHOLDER", p("10"), none(), Map.of(third, Set.of(holder))));
        // a director link is not ownership, so it cannot form an ownership loop
        assertNull(ClientLinkRules.problem(entity, holder, null, "DIRECTOR", null, none(), owns));
    }
}
