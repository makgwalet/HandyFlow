package za.co.handyflow.platform.internalaudit;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.internalaudit.application.internal.ImportRules;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.*;

class ImportRulesTest {
    private static final LocalDate TODAY = LocalDate.of(2026, 12, 8);

    @Test
    void aGoodBankFileIsParsed() {
        var p = ImportRules.parse("BANK", "date,amount,description,reference,type\n2026-03-01,1500.50,Rent,INV1,DEBIT\n2026-03-02,20,Refund,,CREDIT\n2026-03-03,5,No type,,\n", TODAY);
        assertTrue(p.ok(), p.errors().toString());
        assertEquals(3, p.rows().size());
        assertEquals(new BigDecimal("1500.50"), p.rows().get(0).amount());
        assertEquals("CREDIT", p.rows().get(1).type());
        assertEquals("DEBIT", p.rows().get(2).type());
        assertNull(p.rows().get(1).reference());
    }

    @Test
    void aGoodJournalFileIsParsedAndHasNoType() {
        var p = ImportRules.parse("JOURNAL", "Date, Number, Amount, Description\n2026-01-31,J-1,100000,\"Accrual, year end\"\n", TODAY);
        assertTrue(p.ok(), p.errors().toString());
        assertEquals("J-1", p.rows().get(0).number());
        assertEquals("Accrual, year end", p.rows().get(0).description());
        assertNull(p.rows().get(0).type());
    }

    @Test
    void columnsAreChecked() {
        assertFalse(ImportRules.parse("BANK", "when,amount\n2026-01-01,5", TODAY).ok());
        assertFalse(ImportRules.parse("BANK", "date\n2026-01-01", TODAY).ok());
        assertFalse(ImportRules.parse("BANK", "date,amount\n", TODAY).ok());
        assertFalse(ImportRules.parse("BANK", "", TODAY).ok());
        assertFalse(ImportRules.parse(null, "date,amount\n2026-01-01,5", TODAY).ok());
        assertFalse(ImportRules.parse("PAYROLL", "date,amount\n2026-01-01,5", TODAY).ok());
    }

    @Test
    void eachBadRowIsNamed() {
        var p = ImportRules.parse("BANK", "date,amount,type\n31/03/2026,5,DEBIT\n2026-03-01,abc,DEBIT\n2026-03-01,-5,DEBIT\n2026-03-01,5,SIDEWAYS\n2027-01-01,5,DEBIT\n2026-03-01,1.234,DEBIT\n", TODAY);
        assertFalse(p.ok());
        assertEquals(6, p.errors().size());
        assertTrue(p.errors().get(0).startsWith("Row 1:"));
        assertTrue(p.errors().get(5).startsWith("Row 6:"));
    }

    @Test
    void oneBadRowStopsTheWholeFile() {
        var p = ImportRules.parse("BANK", "date,amount\n2026-03-01,5\nbad,5\n", TODAY);
        assertEquals(1, p.rows().size());
        assertNotNull(ImportRules.commitProblem(p, "f.csv", 0));
    }

    @Test
    void errorsAreCapped() {
        StringBuilder sb = new StringBuilder("date,amount\n");
        for (int i = 0; i < 100; i++) sb.append("bad,bad\n");
        var p = ImportRules.parse("BANK", sb.toString(), TODAY);
        assertTrue(p.tooManyErrors());
        assertTrue(p.errors().size() <= ImportRules.MAX_ERRORS + 1);
    }

    @Test
    void sizeLimitsApply() {
        StringBuilder sb = new StringBuilder("date,amount\n");
        for (int i = 0; i <= ImportRules.MAX_ROWS; i++) sb.append("2026-03-01,5\n");
        assertFalse(ImportRules.parse("BANK", sb.toString(), TODAY).ok());
        var ok = ImportRules.parse("BANK", "date,amount\n2026-03-01,5\n", TODAY);
        assertNull(ImportRules.commitProblem(ok, "f.csv", 0));
        assertNotNull(ImportRules.commitProblem(ok, "f.csv", ImportRules.MAX_TOTAL_ROWS));
        assertNotNull(ImportRules.commitProblem(ok, " ", 0));
    }

    @Test
    void handlesWindowsLineEndingsAndABom() {
        var p = ImportRules.parse("BANK", "\uFEFFdate,amount\r\n2026-03-01,5\r\n", TODAY);
        assertTrue(p.ok(), p.errors().toString());
    }
}
