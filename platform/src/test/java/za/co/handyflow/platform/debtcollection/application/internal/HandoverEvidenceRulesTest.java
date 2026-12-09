package za.co.handyflow.platform.debtcollection.application.internal;

import org.junit.jupiter.api.Test;

import java.util.*;

import static org.junit.jupiter.api.Assertions.*;

class HandoverEvidenceRulesTest {
    static UUID id(int n) { return new UUID(0, n); }

    @Test void ownEvidenceIsFine() { assertTrue(HandoverEvidenceRules.foreign(Set.of(id(1), id(2)), List.of(id(1), id(2), id(3))).isEmpty()); }
    @Test void anotherCasesEvidenceIsFlagged() { assertEquals(Set.of(id(9)), HandoverEvidenceRules.foreign(Set.of(id(1), id(9)), List.of(id(1)))); }
    @Test void nothingRequestedIsFine() { assertTrue(HandoverEvidenceRules.foreign(null, List.of(id(1))).isEmpty()); assertTrue(HandoverEvidenceRules.foreign(Set.of(), null).isEmpty()); }
    @Test void everythingIsForeignWhenTheCaseHasNone() { assertEquals(2, HandoverEvidenceRules.foreign(Set.of(id(1), id(2)), null).size()); }
    @Test void detectsANullId() { assertTrue(HandoverEvidenceRules.hasNull(Arrays.asList(id(1), null))); assertFalse(HandoverEvidenceRules.hasNull(List.of(id(1)))); assertFalse(HandoverEvidenceRules.hasNull(null)); }
}
