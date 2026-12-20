package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class InsAccessRulesTest {
    @Test void noScopeMeansNoLimit() {
        assertTrue(InsAccessRules.allows(null, "MOTOR"));
        assertTrue(InsAccessRules.allows(Set.of(), "MOTOR"));
        assertFalse(InsAccessRules.limited(Set.of()));
    }
    @Test void aScopedUserSeesOnlyTheirLines() {
        assertTrue(InsAccessRules.allows(Set.of("MOTOR"), "MOTOR"));
        assertFalse(InsAccessRules.allows(Set.of("MOTOR"), "PROPERTY"));
    }
    @Test void limitSql() {
        assertEquals(" ", InsAccessRules.limitSql(null, "p.line_of_business"));
        assertEquals(" AND p.line_of_business IN (?,?) ", InsAccessRules.limitSql(List.of("MOTOR", "PROPERTY"), "p.line_of_business"));
    }
    @Test void scopeProblem() {
        assertNull(InsAccessRules.scopeProblem(null));
        assertNull(InsAccessRules.scopeProblem(List.of("MOTOR", "LIABILITY")));
        assertNotNull(InsAccessRules.scopeProblem(List.of("MOTOR", "BOATS")));
    }
    @Test void settlementApproval() {
        BigDecimal ten = new BigDecimal("10000");
        assertFalse(InsAccessRules.settlementNeedsApproval(false, null, new BigDecimal("999999")));
        assertTrue(InsAccessRules.settlementNeedsApproval(true, null, new BigDecimal("1")));
        assertFalse(InsAccessRules.settlementNeedsApproval(true, ten, ten));
        assertTrue(InsAccessRules.settlementNeedsApproval(true, ten, new BigDecimal("10000.01")));
        assertFalse(InsAccessRules.settlementNeedsApproval(true, ten, null));
    }
}
