package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.SalesReportRules.*;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class SalesReportRulesTest {
    private static BigDecimal d(String s) { return new BigDecimal(s); }
    private static Part p(String k, long n, String a, String v) { return new Part(k, n, d(a), d(v)); }

    @Test void draftsAndCancelledInvoicesAreNotSales() {
        String sql = SalesReportRules.invoicedSql(GroupBy.MONTH);
        assertTrue(sql.contains("status NOT IN ('DRAFT','CANCELLED')") && sql.contains("issued_at IS NOT NULL"));
        assertTrue(sql.contains("tenant_id = ?") && sql.contains("deleted_at IS NULL"));
    }

    @Test void onlyCreditNotesThatTookEffectCount() {
        String sql = SalesReportRules.creditedSql(GroupBy.MONTH);
        assertTrue(sql.contains("c.status = 'ISSUED'") && sql.contains("c.tenant_id = ?") && sql.contains("i.tenant_id = c.tenant_id"));
    }

    @Test void theDayIsTheCompanysNotUtc() {
        assertTrue(SalesReportRules.invoicedSql(GroupBy.MONTH).contains("AT TIME ZONE 'Africa/Johannesburg'"));
        assertTrue(SalesReportRules.creditedSql(GroupBy.CUSTOMER).contains("AT TIME ZONE 'Africa/Johannesburg'"));
    }

    @Test void customersAreGroupedByTheInvoicesCustomer() {
        assertTrue(SalesReportRules.creditedSql(GroupBy.CUSTOMER).contains("CAST(i.customer_id AS text)"));
        assertTrue(SalesReportRules.invoicedSql(GroupBy.CUSTOMER).contains("CAST(customer_id AS text)"));
    }

    @Test void threeMarkersEach() {
        assertEquals(3L, SalesReportRules.invoicedSql(GroupBy.MONTH).chars().filter(c -> c == '?').count());
        assertEquals(3L, SalesReportRules.creditedSql(GroupBy.CUSTOMER).chars().filter(c -> c == '?').count());
    }

    @Test void monthsRunOldestFirstAndCreditsNet() {
        List<Line> lines = SalesReportRules.merge(GroupBy.MONTH,
                List.of(p("2026-11", 4, "1000", "150"), p("2026-09", 2, "500", "75")), List.of(p("2026-11", 1, "100", "15"), p("2026-10", 1, "40", "6")));
        assertEquals(List.of("2026-09", "2026-10", "2026-11"), lines.stream().map(Line::key).toList());
        Line nov = lines.get(2);
        assertEquals(d("900"), nov.net());
        assertEquals(d("135"), nov.netVat());
        assertEquals(d("1035"), nov.netTotal());
        assertEquals(d("-40"), lines.get(1).net(), "credits with no sales in the month show as negative sales");
    }

    @Test void customersBiggestFirstWithWalkInsLast() {
        List<Line> lines = SalesReportRules.merge(GroupBy.CUSTOMER,
                List.of(p("a", 1, "100", "0"), p("b", 1, "900", "0"), p(null, 1, "50", "0")), List.of());
        assertEquals("b", lines.get(0).key());
        assertEquals("a", lines.get(1).key());
        assertNull(lines.get(2).key());
    }

    @Test void totalsAddUp() {
        var t = SalesReportRules.totals(SalesReportRules.merge(GroupBy.MONTH, List.of(p("2026-11", 4, "1000", "150")), List.of(p("2026-11", 1, "100", "15"))));
        assertEquals(4L, t.invoices());
        assertEquals(1L, t.creditNotes());
        assertEquals(d("900"), t.net());
        assertEquals(d("1035"), t.netTotal());
    }

    @Test void thePeriodMustMakeSense() {
        LocalDate a = LocalDate.of(2026, 1, 1);
        assertNull(SalesReportRules.problem(a, a));
        assertNotNull(SalesReportRules.problem(null, a));
        assertNotNull(SalesReportRules.problem(a, a.minusDays(1)));
        assertNotNull(SalesReportRules.problem(a, a.plusYears(11)));
    }

    @Test void groupingDefaultsToMonth() {
        assertEquals(GroupBy.MONTH, GroupBy.parse(null));
        assertEquals(GroupBy.MONTH, GroupBy.parse("x"));
        assertEquals(GroupBy.CUSTOMER, GroupBy.parse(" Customer "));
    }
}
