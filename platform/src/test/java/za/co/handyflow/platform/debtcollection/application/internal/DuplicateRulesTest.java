package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.debtcollection.application.internal.DuplicateRules.Case;
import za.co.handyflow.platform.debtcollection.application.internal.DuplicateRules.Group;
import za.co.handyflow.platform.debtcollection.application.internal.DuplicateRules.Reason;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DuplicateRulesTest {

    private static Case c(String number, String name, String email, String phone, UUID customer, String owed) {
        return new Case(UUID.randomUUID(), number, customer, name, email, phone, "OPEN", new BigDecimal(owed));
    }

    @Test
    void nameKeyIgnoresCaseOrderAndPunctuation() {
        assertEquals(DuplicateRules.nameKey("Smith, John"), DuplicateRules.nameKey("  john   SMITH "));
        assertEquals("", DuplicateRules.nameKey(" -- "));
        assertEquals("", DuplicateRules.nameKey(null));
        assertFalse(DuplicateRules.nameKey("John Smith").equals(DuplicateRules.nameKey("John Smyth")));
    }

    @Test
    void sharedEmailOrPhoneIsAStrongMatchEvenWithDifferentNames() {
        List<Group> g = DuplicateRules.find(List.of(
                c("DC-1", "Acme Pty", "Pay@Acme.co.za", null, null, "100"),
                c("DC-2", "ACME (Pty) Ltd", " pay@acme.co.za", null, null, "50")));
        assertEquals(1, g.size());
        assertTrue(g.get(0).strong());
        assertTrue(g.get(0).reasons().contains(Reason.EMAIL));
        assertEquals(new BigDecimal("150"), g.get(0).combinedOutstanding());
        List<Group> p = DuplicateRules.find(List.of(
                c("DC-1", "A", null, "082 123 4567", null, "10"), c("DC-2", "B", null, "+27 82 123 4567", null, "10")));
        assertEquals(1, p.size());
        assertTrue(p.get(0).reasons().contains(Reason.PHONE));
    }

    @Test
    void aSharedNameAloneIsWeak() {
        List<Group> g = DuplicateRules.find(List.of(c("DC-1", "John Smith", null, null, null, "10"), c("DC-2", "Smith John", null, null, null, "10")));
        assertEquals(1, g.size());
        assertFalse(g.get(0).strong());
        assertEquals(java.util.Set.of(Reason.NAME), g.get(0).reasons());
    }

    @Test
    void chainsOfMatchesFormOneGroupAndUnrelatedCasesAreLeftOut() {
        List<Group> g = DuplicateRules.find(List.of(
                c("DC-1", "A One", "a@x.com", null, null, "10"),
                c("DC-2", "B Two", "a@x.com", "0821111111", null, "10"),
                c("DC-3", "C Three", null, "0821111111", null, "10"),
                c("DC-4", "D Four", "d@x.com", null, null, "10")));
        assertEquals(1, g.size());
        assertEquals(3, g.get(0).cases().size());
    }

    @Test
    void sameCustomerCountsAndBlankContactsNeverMatch() {
        UUID cust = UUID.randomUUID();
        assertEquals(1, DuplicateRules.find(List.of(c("DC-1", "A", null, null, cust, "1"), c("DC-2", "B", null, null, cust, "1"))).size());
        assertEquals(0, DuplicateRules.find(List.of(c("DC-1", "A", "", " ", null, "1"), c("DC-2", "B", "", null, null, "1"))).size());
        assertEquals(0, DuplicateRules.find(List.of()).size());
    }

    @Test
    void strongGroupsComeBeforeWeakOnesThenLargestFirst() {
        List<Group> g = DuplicateRules.find(List.of(
                c("DC-1", "Same Name", null, null, null, "9000"), c("DC-2", "Name Same", null, null, null, "9000"),
                c("DC-3", "X", "e@x.com", null, null, "5"), c("DC-4", "Y", "e@x.com", null, null, "5"),
                c("DC-5", "P", "f@x.com", null, null, "50"), c("DC-6", "Q", "f@x.com", null, null, "50")));
        assertEquals(3, g.size());
        assertTrue(g.get(0).strong() && g.get(1).strong() && !g.get(2).strong());
        assertEquals(new BigDecimal("100"), g.get(0).combinedOutstanding());
    }
}
