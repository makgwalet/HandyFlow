package za.co.handyflow.platform.projects.application.internal;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class ContractFormRulesTest {
    @Test void formAndReferenceAreJoined() {
        assertEquals("JBCC PBA · ABC-1", ContractFormRules.line("JBCC_PBA", " ABC-1 "));
        assertEquals("NEC4", ContractFormRules.line("NEC4", null));
        assertEquals("ABC-1", ContractFormRules.line(null, "ABC-1"));
        assertEquals("ABC-1", ContractFormRules.line("OTHER", "ABC-1"));
        assertNull(ContractFormRules.line("", " "));
        assertEquals("Lump sum · X", ContractFormRules.line("LUMP_SUM", "X"));
    }
}
