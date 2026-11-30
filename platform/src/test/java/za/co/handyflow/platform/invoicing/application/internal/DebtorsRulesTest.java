package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.DebtorsRules.Row;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class DebtorsRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static Row row(String cur, String d30, String d60, String d90, String d90p, long n) {
        BigDecimal t = d(cur).add(d(d30)).add(d(d60)).add(d(d90)).add(d(d90p));
        return new Row(UUID.randomUUID(), null, n, d(cur), d(d30), d(d60), d(d90), d(d90p), t);
    }

    @Test void onlyOpenInvoicesOfTheCompanyAreCounted() {
        String sql = DebtorsRules.sql();
        assertTrue(sql.contains("tenant_id = ?") && sql.contains("deleted_at IS NULL"));
        assertTrue(sql.contains("status IN ('ISSUED','PARTIALLY_PAID','OVERDUE')"), sql);
        assertFalse(sql.contains("'DRAFT'") || sql.contains("'PAID'") || sql.contains("'CANCELLED'"));
    }

    @Test void whatIsOwedTakesOffPaymentsCreditsAndWriteOffs() {
        assertTrue(DebtorsRules.BALANCE.contains("total - amount_paid"));
        assertTrue(DebtorsRules.BALANCE.contains("credited_amount") && DebtorsRules.BALANCE.contains("written_off_amount"));
        assertTrue(DebtorsRules.BALANCE.startsWith("GREATEST("), "never below zero");
    }

    @Test void theBandsMatchTheCustomerAccountPage() {
        String sql = DebtorsRules.sql();
        assertTrue(sql.contains("late <= 0") && sql.contains("BETWEEN 1 AND 30") && sql.contains("BETWEEN 31 AND 60")
                && sql.contains("BETWEEN 61 AND 90") && sql.contains("late > 90"));
        assertTrue(DebtorsRules.LATE.startsWith("COALESCE("), "no due date means not yet due");
    }

    @Test void parametersAreMarkersNotValues() {
        // today is the first marker (inside the subquery's select), the tenant the second.
        String sql = DebtorsRules.sql();
        assertEquals(2L, sql.chars().filter(c -> c == '?').count());
    }

    @Test void totalsAddEveryBand() {
        var t = DebtorsRules.totals(List.of(row("100", "50", "0", "0", "0", 2), row("0", "0", "200", "0", "300", 3)));
        assertEquals(2L, t.customers());
        assertEquals(5L, t.invoices());
        assertEquals(d("100"), t.current());
        assertEquals(d("650"), t.total());
        assertEquals(d("550"), t.overdue());
        assertEquals(85, DebtorsRules.overduePercent(t));
    }

    @Test void nothingOwedIsZeroPercentLate() {
        assertEquals(0, DebtorsRules.overduePercent(DebtorsRules.totals(List.of())));
        assertEquals(d("0"), DebtorsRules.totals(List.of()).total());
    }

    @Test void aRowSaysHowMuchIsLate() {
        assertEquals(d("350"), row("10", "50", "100", "0", "200", 1).overdue());
    }
}
