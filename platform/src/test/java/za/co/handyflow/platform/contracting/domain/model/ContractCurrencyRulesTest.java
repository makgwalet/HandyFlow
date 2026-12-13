package za.co.handyflow.platform.contracting.domain.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class ContractCurrencyRulesTest {
    @Test
    void blankMeansRandAndCodesAreTidied() {
        assertEquals("ZAR", ContractCurrencyRules.check(null));
        assertEquals("ZAR", ContractCurrencyRules.check("  "));
        assertEquals("USD", ContractCurrencyRules.check(" usd "));
    }

    @Test
    void unknownCodesAreRefusedWithTheList() {
        IllegalArgumentException e = assertThrows(IllegalArgumentException.class, () -> ContractCurrencyRules.check("XYZ"));
        assertTrue(e.getMessage().contains("ZAR"));
    }
}
