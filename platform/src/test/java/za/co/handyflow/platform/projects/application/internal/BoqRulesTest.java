package za.co.handyflow.platform.projects.application.internal;

import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.*;

class BoqRulesTest {

    private static BigDecimal d(String s) { return new BigDecimal(s); }

    @Test void numbers() {
        assertEquals(d("1234.50"), BoqRules.parseNumber("R 1 234,50"));
        assertEquals(d("1234.50"), BoqRules.parseNumber("1,234.50"));
        assertEquals(d("1234567"), BoqRules.parseNumber("1,234,567"));
        assertEquals(d("1234567"), BoqRules.parseNumber("1.234.567"));
        assertEquals(d("1234.5"), BoqRules.parseNumber("1234.5"));
        assertEquals(d("-5"), BoqRules.parseNumber("(5)"));
        assertNull(BoqRules.parseNumber("abc"));
        assertNull(BoqRules.parseNumber(""));
    }

    @Test void headerWithQtyAndRate() {
        String t = "Item,Description,Qty,Rate,Amount\n1,Site establishment,1,\"25,000.00\",\"25,000.00\"\n2,Bricks,100,12.50,\n,Preliminaries,,,\n";
        BoqRules.Result r = BoqRules.parse(t);
        assertEquals(2, r.rows().size());
        assertEquals("1 Site establishment", r.rows().get(0).description());
        assertEquals(d("25000.00"), r.rows().get(0).amount());
        assertEquals(d("1250.00"), r.rows().get(1).amount());
        assertEquals(1, r.skippedHeadings());
        assertTrue(r.problems().isEmpty());
    }

    @Test void tabSeparatedWithoutHeader() {
        BoqRules.Result r = BoqRules.parse("Excavations\t1000\nFoundations\t2 500,00\n");
        assertEquals(2, r.rows().size());
        assertEquals(d("2500.00"), r.rows().get(1).amount());
    }

    @Test void problems() {
        assertFalse(BoqRules.parse("").problems().isEmpty());
        assertFalse(BoqRules.parse("Description,Amount\nOnly text,abc\n").problems().isEmpty());
        BoqRules.Result neg = BoqRules.parse("Description,Amount\nCredit,-50\nGood,10\n");
        assertEquals(1, neg.rows().size());
        assertEquals(1, neg.problems().size());
        assertFalse(BoqRules.parse("Description,Amount\n,100\n").problems().isEmpty());
    }

    @Test void semicolonAndQuotes() {
        BoqRules.Result r = BoqRules.parse("Description;Total\n\"Paint, two coats\";R 1 200,00\n");
        assertEquals("Paint, two coats", r.rows().get(0).description());
        assertEquals(d("1200.00"), r.rows().get(0).amount());
    }
}
