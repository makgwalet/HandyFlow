package za.co.handyflow.platform.contracting.domain;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.contracting.domain.model.ContractSearchRules;

import static org.junit.jupiter.api.Assertions.*;

class ContractSearchRulesTest {
    @Test
    void nothingTypedMeansNoSearch() {
        assertNull(ContractSearchRules.pattern(null));
        assertNull(ContractSearchRules.pattern("   "));
    }

    @Test
    void lowerCasesTrimsAndWrapsInPercent() {
        assertEquals("%khumalo%", ContractSearchRules.pattern("  KhUmAlO "));
    }

    @Test
    void likeCharactersTypedByThePersonAreTakenLiterally() {
        assertEquals("%50\\%%", ContractSearchRules.pattern("50%"));
        assertEquals("%a\\_b%", ContractSearchRules.pattern("a_b"));
        assertEquals("%a\\\\b%", ContractSearchRules.pattern("a\\b"));
    }

    @Test
    void longTextIsCut() {
        assertEquals(ContractSearchRules.MAX_LENGTH + 2, ContractSearchRules.pattern("x".repeat(500)).length());
    }
}
