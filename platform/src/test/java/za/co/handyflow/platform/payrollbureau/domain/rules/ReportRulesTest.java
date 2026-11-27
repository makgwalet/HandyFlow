package za.co.handyflow.platform.payrollbureau.domain.rules;

import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

class ReportRulesTest {
    @Test void rangeChecks() {
        assertNull(ReportRules.rangeProblem(LocalDate.of(2026, 1, 1), LocalDate.of(2026, 12, 31)));
        assertNotNull(ReportRules.rangeProblem(null, LocalDate.of(2026, 12, 31)));
        assertNotNull(ReportRules.rangeProblem(LocalDate.of(2026, 12, 31), LocalDate.of(2026, 1, 1)));
        assertNotNull(ReportRules.rangeProblem(LocalDate.of(2020, 1, 1), LocalDate.of(2026, 1, 1)));
    }
    @Test void daysBetween() {
        Instant a = Instant.parse("2026-11-01T08:00:00Z");
        assertEquals(0, ReportRules.days(a, Instant.parse("2026-11-03T08:00:00Z")).compareTo(new BigDecimal("2.0")));
        assertEquals(0, ReportRules.days(a, Instant.parse("2026-11-01T20:00:00Z")).compareTo(new BigDecimal("0.5")));
        assertNull(ReportRules.days(a, null));
        assertNull(ReportRules.days(null, a));
        assertNull(ReportRules.days(Instant.parse("2026-11-03T08:00:00Z"), a));
    }
    @Test void averageIgnoresMissing() {
        assertEquals(0, ReportRules.average(Arrays.asList(new BigDecimal("1.0"), null, new BigDecimal("2.0"))).compareTo(new BigDecimal("1.5")));
        assertNull(ReportRules.average(Arrays.asList((BigDecimal) null)));
        assertNull(ReportRules.average(List.of()));
    }
    @Test void lateIsJudgedInSouthAfricanTime() {
        LocalDate pay = LocalDate.of(2026, 11, 25);
        // 22:30 UTC on the 25th is 00:30 on the 26th in Johannesburg: late
        assertTrue(ReportRules.finalisedLate(Instant.parse("2026-11-25T22:30:00Z"), pay));
        assertFalse(ReportRules.finalisedLate(Instant.parse("2026-11-25T10:00:00Z"), pay));
        assertFalse(ReportRules.finalisedLate(Instant.parse("2026-11-20T10:00:00Z"), pay));
        assertFalse(ReportRules.finalisedLate(null, pay));
    }
    @Test void csvQuotesAndStopsFormulas() {
        assertEquals("plain", ReportRules.csvCell("plain"));
        assertEquals("\"a,b\"", ReportRules.csvCell("a,b"));
        assertEquals("\"say \"\"hi\"\"\"", ReportRules.csvCell("say \"hi\""));
        assertEquals("'=SUM(A1)", ReportRules.csvCell("=SUM(A1)"));
        assertEquals("'@cmd", ReportRules.csvCell("@cmd"));
        assertEquals("'-1+1", ReportRules.csvCell("-1+1"));
        assertEquals("-5.50", ReportRules.csvCell(new BigDecimal("-5.50")));
        assertEquals("-3", ReportRules.csvCell(-3));
        assertEquals("", ReportRules.csvCell(null));
    }
    @Test void csvRows() {
        String out = ReportRules.csv(List.of("Client", "Net"), List.of(Arrays.asList((Object) "Acme, Ltd", new BigDecimal("100.00"))));
        assertEquals("Client,Net\r\n\"Acme, Ltd\",100.00\r\n", out);
    }
    @Test void fileNames() {
        assertEquals("report-leave-balances.csv", ReportRules.fileName("leave-balances", null, null, "csv"));
        assertEquals("report-payroll-cost-2026-01-01-to-2026-03-31.pdf", ReportRules.fileName("payroll-cost", LocalDate.of(2026, 1, 1), LocalDate.of(2026, 3, 31), "pdf"));
    }
}
