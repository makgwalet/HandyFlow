package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.projects.application.internal.ProjectsEntitlementRules.Mode;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.projects.application.internal.ProjectsEntitlementRules.*;

class ProjectsEntitlementRulesTest {

    @Test void statusBands() {
        assertEquals("NO_LIMIT", status(50, null));
        assertEquals("OK", status(3, 10));
        assertEquals("NEAR", status(8, 10));
        assertEquals("AT_LIMIT", status(10, 10));
        assertEquals("OVER", status(11, 10));
    }

    @Test void onlyEnforceRefusesAndOnlyActiveProjects() {
        assertNull(refusal(Mode.OFF, ACTIVE_PROJECTS, 3, 1, 3, "Core"));
        assertNull(refusal(Mode.MONITOR, ACTIVE_PROJECTS, 3, 1, 3, "Core"));
        assertNull(refusal(Mode.ENFORCE, ACTIVE_PROJECTS, 2, 1, 3, "Core"));
        assertNull(refusal(Mode.ENFORCE, ACTIVE_PROJECTS, 3, 1, null, "Core"));
        assertNull(refusal(Mode.ENFORCE, INTERNAL_USERS, 99, 1, 5, "Starter"));
        String m = refusal(Mode.ENFORCE, ACTIVE_PROJECTS, 3, 1, 3, "Core");
        assertNotNull(m);
        assertTrue(m.contains("Core") && m.contains("3 active projects"), m);
    }

    @Test void extraChargeOnlyPastTheAllowanceAndWithAPrice() {
        assertEquals(new BigDecimal("158"), extraCharge(7, 5, new BigDecimal("79")));
        assertEquals(BigDecimal.ZERO, extraCharge(5, 5, new BigDecimal("79")));
        assertEquals(BigDecimal.ZERO, extraCharge(9, null, new BigDecimal("79")));
        assertEquals(BigDecimal.ZERO, extraCharge(9, 5, null));
    }

    @Test void validatesInputs() {
        assertEquals(Mode.OFF, parse(null));
        assertEquals(Mode.ENFORCE, parse(" enforce "));
        assertThrows(IllegalArgumentException.class, () -> parse("maybe"));
        assertNotNull(limitProblem("BOGUS", 3, null));
        assertNotNull(limitProblem(ACTIVE_PROJECTS, 0, null));
        assertNotNull(limitProblem(ACTIVE_PROJECTS, 3, new BigDecimal("-1")));
        assertNull(limitProblem(INTERNAL_USERS, null, null));
        assertNull(tierCodeProblem("STARTER", "Starter"));
        assertNotNull(tierCodeProblem("starter", "Starter"));
        assertNotNull(tierCodeProblem("STARTER", " "));
    }
}
