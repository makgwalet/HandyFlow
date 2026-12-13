package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class PermitRulesTest {
    private static final LocalDate D = LocalDate.of(2026, 12, 12);

    @Test void permitNeedsTypeHolderAndSaneDates() {
        assertNull(PermitRules.permitProblem("HOT_WORK", D, D.plusDays(1), "Sipho"));
        assertNotNull(PermitRules.permitProblem("WELDING", D, D, "Sipho"));
        assertNotNull(PermitRules.permitProblem("HOT_WORK", D, D, " "));
        assertNotNull(PermitRules.permitProblem("HOT_WORK", D, D.minusDays(1), "Sipho"));
        assertNotNull(PermitRules.permitProblem("HOT_WORK", null, D, "Sipho"));
    }

    @Test void effectiveStatusFollowsTheDates() {
        assertEquals("ACTIVE", PermitRules.effectiveStatus("ISSUED", D, D, D));
        assertEquals("EXPIRED", PermitRules.effectiveStatus("ISSUED", D.minusDays(3), D.minusDays(1), D));
        assertEquals("PENDING", PermitRules.effectiveStatus("ISSUED", D.plusDays(1), D.plusDays(2), D));
        assertEquals("CLOSED", PermitRules.effectiveStatus("CLOSED", D.minusDays(3), D.minusDays(1), D));
    }

    @Test void onlyIssuedPermitsClose() {
        assertNull(PermitRules.closeProblem("ISSUED"));
        assertNotNull(PermitRules.closeProblem("CLOSED"));
        assertNotNull(PermitRules.closeProblem("CANCELLED"));
    }

    @Test void inductionStates() {
        assertEquals("NONE", PermitRules.inductionState(null, D));
        assertEquals("EXPIRED", PermitRules.inductionState(D.minusDays(1), D));
        assertEquals("EXPIRING", PermitRules.inductionState(D, D));
        assertEquals("EXPIRING", PermitRules.inductionState(D.plusDays(30), D));
        assertEquals("VALID", PermitRules.inductionState(D.plusDays(31), D));
        assertNull(PermitRules.inductionProblem("Thandi", D, null));
        assertNotNull(PermitRules.inductionProblem("Thandi", D, D.minusDays(1)));
        assertNotNull(PermitRules.inductionProblem("", D, null));
    }
}
