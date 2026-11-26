package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class InputRulesTest {
    private static final LocalDate D = LocalDate.of(2026, 12, 20);
    private final UUID id = UUID.randomUUID();
    private static InputRules.Draft d(String type, Object emp, Object comp, String amt, String first, String last, String idn, LocalDate start, LocalDate end, String gross, String bank, String acc, String br) {
        return new InputRules.Draft(type, emp, comp, amt == null ? null : new BigDecimal(amt), first, last, idn, start, end, gross == null ? null : new BigDecimal(gross), bank, acc, br);
    }

    @Test void editOnlyWhileOpenAndBeforeCutoff() {
        assertNull(InputRules.editProblem("OPEN", null, D));
        assertNull(InputRules.editProblem("OPEN", D, D));
        assertNotNull(InputRules.editProblem("OPEN", D.minusDays(1), D));
        assertNotNull(InputRules.editProblem("SUBMITTED", null, D));
        assertNotNull(InputRules.editProblem("CLOSED", null, D));
    }
    @Test void reopenRules() {
        assertNull(InputRules.reopenProblem("SUBMITTED", D, D, false));
        assertNotNull(InputRules.reopenProblem("SUBMITTED", D, D, true));
        assertNotNull(InputRules.reopenProblem("OPEN", D, D, false));
        assertNotNull(InputRules.reopenProblem("SUBMITTED", D.minusDays(1), D, false));
    }
    @Test void variablePay() {
        assertNull(InputRules.lineProblem(d("VARIABLE_PAY", id, id, "250.50", null, null, null, null, null, null, null, null, null)));
        assertNotNull(InputRules.lineProblem(d("VARIABLE_PAY", null, id, "250", null, null, null, null, null, null, null, null, null)));
        assertNotNull(InputRules.lineProblem(d("VARIABLE_PAY", id, null, "250", null, null, null, null, null, null, null, null, null)));
        assertNotNull(InputRules.lineProblem(d("VARIABLE_PAY", id, id, "0", null, null, null, null, null, null, null, null, null)));
        assertNotNull(InputRules.lineProblem(d("VARIABLE_PAY", id, id, "1.234", null, null, null, null, null, null, null, null, null)));
    }
    @Test void starter() {
        assertNull(InputRules.lineProblem(d("STARTER", null, null, null, "Sipho", "Dlamini", "8001015009087", D, null, "18000", null, null, null)));
        assertNull(InputRules.lineProblem(d("STARTER", null, null, null, "Sipho", "Dlamini", null, D, null, "18000", null, null, null)));
        assertNotNull(InputRules.lineProblem(d("STARTER", null, null, null, "Sipho", "", null, D, null, "18000", null, null, null)));
        assertNotNull(InputRules.lineProblem(d("STARTER", null, null, null, "Sipho", "D", "123", D, null, "18000", null, null, null)));
        assertNotNull(InputRules.lineProblem(d("STARTER", null, null, null, "Sipho", "D", null, null, null, "18000", null, null, null)));
    }
    @Test void leaver() {
        assertNull(InputRules.lineProblem(d("LEAVER", id, null, null, null, null, null, null, D, null, null, null, null)));
        assertNotNull(InputRules.lineProblem(d("LEAVER", id, null, null, null, null, null, null, null, null, null, null, null)));
    }
    @Test void change() {
        assertNull(InputRules.lineProblem(d("CHANGE", id, null, null, null, null, null, null, null, "21000", null, null, null)));
        assertNull(InputRules.lineProblem(d("CHANGE", id, null, null, null, null, null, null, null, null, "FNB", "62001234567", "250655")));
        assertNotNull(InputRules.lineProblem(d("CHANGE", id, null, null, null, null, null, null, null, null, "FNB", "", "250655")));
        assertNotNull(InputRules.lineProblem(d("CHANGE", id, null, null, null, null, null, null, null, null, null, null, null)));
    }
    @Test void unknownType() {
        assertNotNull(InputRules.lineProblem(d("OTHER", id, id, "1", null, null, null, null, null, null, null, null, null)));
        assertNotNull(InputRules.lineProblem(d(null, id, id, "1", null, null, null, null, null, null, null, null, null)));
    }
}
