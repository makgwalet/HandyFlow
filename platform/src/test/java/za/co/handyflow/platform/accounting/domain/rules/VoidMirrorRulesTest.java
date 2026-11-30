package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.VoidMirrorRules.Posted;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class VoidMirrorRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static final UUID AR = UUID.randomUUID(), REV = UUID.randomUUID(), VAT = UUID.randomUUID(), REV2 = UUID.randomUUID();

    @Test void everyLineIsSwappedWithItsAccountKept() {
        var r = VoidMirrorRules.mirror(List.of(new Posted(AR, d("115"), null), new Posted(REV, null, d("100")), new Posted(VAT, null, d("15"))));
        assertTrue(r.ok());
        assertEquals(AR, r.lines().get(0).accountId());
        assertNull(r.lines().get(0).debit());
        assertEquals(0, d("115").compareTo(r.lines().get(0).credit()));
        assertEquals(0, d("100").compareTo(r.lines().get(1).debit()));
        assertNull(r.lines().get(1).credit());
        assertEquals(0, d("15").compareTo(r.lines().get(2).debit()));
    }

    @Test void aSplitRevenuePostingIsMirroredLineForLine() {
        var r = VoidMirrorRules.mirror(List.of(new Posted(AR, d("115"), null), new Posted(REV, null, d("60")), new Posted(REV2, null, d("40")), new Posted(VAT, null, d("15"))));
        assertTrue(r.ok());
        assertEquals(4, r.lines().size());
    }

    @Test void theMirrorBalances() {
        var r = VoidMirrorRules.mirror(List.of(new Posted(AR, d("115.01"), null), new Posted(REV, null, d("100.01")), new Posted(VAT, null, d("15.00"))));
        BigDecimal dr = r.lines().stream().map(l -> l.debit() == null ? BigDecimal.ZERO : l.debit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal cr = r.lines().stream().map(l -> l.credit() == null ? BigDecimal.ZERO : l.credit()).reduce(BigDecimal.ZERO, BigDecimal::add);
        assertEquals(0, dr.compareTo(cr));
    }

    @Test void anUnbalancedOrEmptyOriginalIsRefusedNotGuessed() {
        assertFalse(VoidMirrorRules.mirror(List.of(new Posted(AR, d("115"), null), new Posted(REV, null, d("100")))).ok());
        assertFalse(VoidMirrorRules.mirror(List.of()).ok());
        assertFalse(VoidMirrorRules.mirror(null).ok());
    }
}
