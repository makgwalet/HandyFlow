package za.co.handyflow.platform.accounting.domain.rules;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.WriteOffPostingRules.Line;
import za.co.handyflow.platform.accounting.domain.rules.WriteOffPostingRules.Role;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class WriteOffPostingRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static Line of(List<Line> l, Role r) { return l.stream().filter(x -> x.role() == r).findFirst().orElse(null); }

    @Test void writeOffSplitsTheVatAndCreditsReceivablesInFull() {
        var l = WriteOffPostingRules.writeOff(d("115.00"), d("15.00"));
        assertEquals(0, d("100.00").compareTo(of(l, Role.BAD_DEBT).debit()));
        assertEquals(0, d("15.00").compareTo(of(l, Role.VAT_RELIEF).debit()));
        assertEquals(0, d("115.00").compareTo(of(l, Role.RECEIVABLE).credit()));
        assertTrue(WriteOffPostingRules.balanced(l));
    }

    @Test void withoutReliefTheWholeAmountIsBadDebtAndNoVatLineAppears() {
        var l = WriteOffPostingRules.writeOff(d("115.00"), BigDecimal.ZERO);
        assertEquals(0, d("115.00").compareTo(of(l, Role.BAD_DEBT).debit()));
        assertNull(of(l, Role.VAT_RELIEF));
        assertTrue(WriteOffPostingRules.balanced(l));
    }

    @Test void reversalIsTheExactMirror() {
        var l = WriteOffPostingRules.reversal(d("115.00"), d("15.00"));
        assertEquals(0, d("100.00").compareTo(of(l, Role.BAD_DEBT).credit()));
        assertEquals(0, d("15.00").compareTo(of(l, Role.VAT_RELIEF).credit()));
        assertEquals(0, d("115.00").compareTo(of(l, Role.RECEIVABLE).debit()));
        assertTrue(WriteOffPostingRules.balanced(l));
    }

    @Test void recoveryIsIncomeWithTheVatGivenBack() {
        var l = WriteOffPostingRules.recovery(d("57.50"), d("7.50"));
        assertEquals(0, d("57.50").compareTo(of(l, Role.BANK).debit()));
        assertEquals(0, d("50.00").compareTo(of(l, Role.RECOVERED).credit()));
        assertEquals(0, d("7.50").compareTo(of(l, Role.VAT_RELIEF).credit()));
        assertTrue(WriteOffPostingRules.balanced(l));
    }

    @Test void recoveryWithoutReliefIsAllIncome() {
        var l = WriteOffPostingRules.recovery(d("50.00"), null);
        assertNull(of(l, Role.VAT_RELIEF));
        assertEquals(0, d("50.00").compareTo(of(l, Role.RECOVERED).credit()));
    }
}
