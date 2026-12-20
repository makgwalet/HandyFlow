package za.co.handyflow.platform.property.domain.model;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static za.co.handyflow.platform.property.domain.model.PropertyGlRules.*;

class PropertyGlRulesTest {
    private static final Codes C = new Codes("1100", "4000", "4100", "2100", "2500");
    private static BigDecimal bd(String s) { return new BigDecimal(s); }

    @Test void rentChargeDebitsReceivablesAndCreditsRentAndVat() {
        List<Line> l = lines("CHARGE", false, "RENT", bd("1000.00"), bd("150.00"), bd("1150.00"), C);
        assertEquals(List.of(new Line("1100", true, bd("1150.00")), new Line("4000", false, bd("1000.00")), new Line("2100", false, bd("150.00"))), l);
    }

    @Test void turnoverGoesToRentAndOpexToOther() {
        assertEquals("4000", lines("CHARGE", false, "TURNOVER", bd("500.00"), bd("0"), bd("500.00"), C).get(1).account());
        assertEquals("4100", lines("CHARGE", false, "OPEX", bd("500.00"), bd("0"), bd("500.00"), C).get(1).account());
        assertEquals("4100", lines("CHARGE", false, "LATE_FEE", bd("500.00"), bd("0"), bd("500.00"), C).get(1).account());
    }

    @Test void depositIsALiabilityNotIncome() {
        assertEquals("2500", lines("CHARGE", false, "DEPOSIT", bd("8500.00"), bd("0"), bd("8500.00"), C).get(1).account());
    }

    @Test void receiptDebitsBankAndCreditsReceivables() {
        assertEquals(List.of(new Line(BANK, true, bd("900.00")), new Line("1100", false, bd("900.00"))), lines("RECEIPT", false, null, bd("900.00"), bd("0"), bd("900.00"), C));
    }

    @Test void creditNoteIsTheChargeTurnedRound() {
        List<Line> l = lines("CREDIT", false, "RENT", bd("100.00"), bd("15.00"), bd("115.00"), C);
        assertEquals(new Line("1100", false, bd("115.00")), l.get(0));
        assertEquals(new Line("4000", true, bd("100.00")), l.get(1));
        assertEquals(new Line("2100", true, bd("15.00")), l.get(2));
    }

    @Test void reversalTurnsTheOriginalRound() {
        List<Line> chargeRev = lines("CHARGE", true, "RENT", bd("1000.00"), bd("0"), bd("1000.00"), C);
        assertEquals(new Line("1100", false, bd("1000.00")), chargeRev.get(0));
        assertEquals(new Line("4000", true, bd("1000.00")), chargeRev.get(1));
        List<Line> receiptRev = lines("RECEIPT", true, null, bd("900.00"), bd("0"), bd("900.00"), C);
        assertEquals(new Line(BANK, false, bd("900.00")), receiptRev.get(0));
        assertEquals(new Line("1100", true, bd("900.00")), receiptRev.get(1));
    }

    @Test void everyJournalBalances() {
        for (String kind : new String[]{"CHARGE", "CREDIT", "RECEIPT"}) for (boolean flip : new boolean[]{false, true}) {
            List<Line> l = lines(kind, flip, "RENT", bd("1000.00"), bd("150.00"), bd("1150.00"), C);
            BigDecimal d = BigDecimal.ZERO, cr = BigDecimal.ZERO;
            for (Line x : l) { if (x.debit()) d = d.add(x.amount()); else cr = cr.add(x.amount()); }
            assertTrue(d.compareTo(cr) == 0, kind + " flip=" + flip);
        }
    }
}
