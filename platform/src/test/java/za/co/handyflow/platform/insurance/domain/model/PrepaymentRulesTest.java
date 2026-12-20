package za.co.handyflow.platform.insurance.domain.model;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import static org.junit.jupiter.api.Assertions.*;

class PrepaymentRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static LocalDate on(int y, int m, int day) { return LocalDate.of(y, m, day); }

    @Test void months_are_whole_months_to_the_nearest() {
        assertEquals(12, PrepaymentRules.months(on(2026, 1, 1), on(2027, 1, 1)));
        assertEquals(3, PrepaymentRules.months(on(2026, 1, 1), on(2026, 4, 1)));
        assertEquals(1, PrepaymentRules.months(on(2026, 1, 1), on(2026, 2, 1)));
        assertEquals(6, PrepaymentRules.months(on(2026, 7, 15), on(2027, 1, 15)));
        assertEquals(0, PrepaymentRules.months(on(2026, 1, 1), on(2026, 1, 1)));
        assertEquals(0, PrepaymentRules.months(null, on(2026, 1, 1)));
    }

    @Test void only_two_months_or_more_are_spread() {
        assertFalse(PrepaymentRules.worthSpreading(1, d("100")));
        assertTrue(PrepaymentRules.worthSpreading(2, d("100")));
        assertFalse(PrepaymentRules.worthSpreading(12, d("0")));
        assertFalse(PrepaymentRules.worthSpreading(12, null));
    }

    @Test void parts_always_add_up_exactly() {
        for (String a : List.of("1000.00", "1000.01", "9999.99", "0.05", "12345.67")) for (int n : new int[]{2, 3, 6, 7, 12}) {
            if (d(a).compareTo(BigDecimal.valueOf(n).multiply(d("0.01"))) < 0) continue;
            BigDecimal sum = PrepaymentRules.split(d(a), n).stream().reduce(BigDecimal.ZERO, BigDecimal::add);
            assertEquals(0, d(a).compareTo(sum));
            assertEquals(n, PrepaymentRules.split(d(a), n).size());
        }
        assertEquals(List.of(d("333.33"), d("333.33"), d("333.34")), PrepaymentRules.split(d("1000.00"), 3));
    }

    @Test void parts_start_in_the_month_cover_starts() {
        List<PrepaymentRules.Part> p = PrepaymentRules.parts(d("1200.00"), on(2026, 11, 15), 3, on(2026, 11, 10));
        assertEquals(3, p.size());
        assertEquals(on(2026, 11, 1), p.get(0).month());
        assertEquals(on(2026, 11, 30), p.get(0).date());
        assertEquals(on(2027, 1, 1), p.get(2).month());
        assertEquals(on(2027, 1, 31), p.get(2).date());
        assertEquals(0, d("400.00").compareTo(p.get(1).amount()));
    }

    @Test void a_late_payment_catches_up_on_the_payment_date() {
        List<PrepaymentRules.Part> p = PrepaymentRules.parts(d("1200.00"), on(2026, 10, 1), 3, on(2026, 12, 20));
        assertEquals(on(2026, 12, 20), p.get(0).date());   // October's part, paid in December
        assertEquals(on(2026, 12, 20), p.get(1).date());
        assertEquals(on(2026, 12, 31), p.get(2).date());
    }

    @Test void settings_and_unpay_rules() {
        assertNull(PrepaymentRules.configProblem(false, false, null));
        assertNotNull(PrepaymentRules.configProblem(true, false, UUID.randomUUID()));
        assertNotNull(PrepaymentRules.configProblem(true, true, null));
        assertNull(PrepaymentRules.configProblem(true, true, UUID.randomUUID()));
        assertNull(PrepaymentRules.unpayProblem(0));
        assertEquals("1 month has already been moved to expense. Reverse those journals in Accounting first, then put the payment back as unpaid.", PrepaymentRules.unpayProblem(1));
        assertTrue(PrepaymentRules.unpayProblem(5).startsWith("5 months have"));
    }
}
