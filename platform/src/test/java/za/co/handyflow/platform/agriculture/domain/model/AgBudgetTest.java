package za.co.handyflow.platform.agriculture.domain.model;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.shared.TenantId;

import java.math.BigDecimal;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class AgBudgetTest {

    private static final TenantId T = TenantId.of(UUID.randomUUID());
    private static final UUID FARM = UUID.randomUUID(), SEASON = UUID.randomUUID(), ALICE = UUID.randomUUID(), BOB = UUID.randomUUID();

    private static AgBudget draft() { return AgBudget.create(T, FARM, SEASON, " Maize 2027 ", null, 1, ALICE, "Alice"); }

    @Test
    @DisplayName("a new budget is a draft, trimmed, remembers who prepared it, and is revision 1")
    void created() {
        AgBudget b = draft();
        assertEquals("DRAFT", b.getStatus());
        assertEquals("Maize 2027", b.getName());
        assertEquals(ALICE, b.getPreparedBy());
        assertEquals(1, b.getRevision());
        assertThrows(IllegalArgumentException.class, () -> AgBudget.create(T, FARM, SEASON, " ", null, 1, ALICE, "Alice"));
        assertThrows(IllegalArgumentException.class, () -> AgBudget.create(T, null, SEASON, "x", null, 1, ALICE, "Alice"));
    }

    @Test
    @DisplayName("writing lines changes who prepared the budget, so the last writer cannot approve")
    void preparedByIsLastWriter() {
        AgBudget b = draft();
        b.linesWritten("Maize 2027", "note", BOB, "Bob");
        assertEquals(BOB, b.getPreparedBy());
        assertEquals("note", b.getNotes());
    }

    @Test
    @DisplayName("approving locks it: lines cannot be written, it cannot be approved twice or deleted, and it can be revised")
    void approvedIsLocked() {
        AgBudget b = draft();
        b.approve(BOB, "Bob");
        assertEquals("APPROVED", b.getStatus());
        assertEquals(BOB, b.getApprovedBy());
        assertNotNull(b.getApprovedAt());
        assertThrows(IllegalStateException.class, () -> b.linesWritten("x", null, ALICE, "Alice"));
        assertThrows(IllegalStateException.class, () -> b.approve(BOB, "Bob"));
        assertThrows(IllegalStateException.class, b::requireDeletable);
        b.requireRevisable();
    }

    @Test
    @DisplayName("an approved budget can be superseded, after which nothing changes it")
    void superseded() {
        AgBudget b = draft();
        assertThrows(IllegalStateException.class, b::supersede);   // a draft cannot be superseded
        b.approve(BOB, "Bob");
        b.supersede();
        assertEquals("SUPERSEDED", b.getStatus());
        assertThrows(IllegalStateException.class, b::requireRevisable);
        assertThrows(IllegalStateException.class, () -> b.linesWritten("x", null, ALICE, "Alice"));
    }

    @Test
    @DisplayName("a line checks its category and amount when it is made")
    void line() {
        UUID budget = UUID.randomUUID();
        AgBudgetLine l = AgBudgetLine.create(T, budget, null, "fuel", new BigDecimal("10.005"));
        assertEquals("FUEL", l.getCategory());
        assertEquals(new BigDecimal("10.01"), l.getAmount());
        assertNull(l.getEnterpriseId());
        assertThrows(IllegalArgumentException.class, () -> AgBudgetLine.create(T, budget, null, "NOPE", BigDecimal.ONE));
        assertThrows(IllegalArgumentException.class, () -> AgBudgetLine.create(T, budget, null, "FUEL", new BigDecimal("-1")));
    }

    @Test
    @DisplayName("a date-range budget has dates and no season, is a period, and follows the same state moves")
    void period() {
        java.time.LocalDate a = java.time.LocalDate.of(2027, 3, 1), z = java.time.LocalDate.of(2028, 2, 28);
        AgBudget b = AgBudget.createPeriod(T, FARM, a, z, "Livestock FY28", null, 1, ALICE, "Alice");
        assertTrue(b.isPeriod());
        assertEquals("PERIOD", b.getKind());
        assertNull(b.getSeasonId());
        assertEquals(a, b.getPeriodStart());
        assertEquals(z, b.getPeriodEnd());
        b.approve(BOB, "Bob");
        assertThrows(IllegalStateException.class, () -> b.linesWritten("x", null, ALICE, "Alice"));
        assertThrows(IllegalArgumentException.class, () -> AgBudget.createPeriod(T, FARM, z, a, "x", null, 1, ALICE, "Alice"));
        assertThrows(IllegalArgumentException.class, () -> AgBudget.createPeriod(T, FARM, null, z, "x", null, 1, ALICE, "Alice"));
        assertFalse(draft().isPeriod());
        assertEquals("SEASON", draft().getKind());
    }
}
