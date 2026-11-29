package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: the general ledger and the comparative report are built from the same sources as the other reports. */
class GeneralLedgerWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    @Test void broughtForwardIsEveryPostingBeforeTheStartAndAccountsSwitchedOffStillWork() throws IOException {
        String s = read("application/internal/GeneralLedgerService.java");
        assertTrue(s.contains("sumsByAccount(tenantId.getValue(), LedgerAggregates.BEGINNING, from.minusDays(1))"));
        assertTrue(s.contains("accounts.findByTenantAndCode("), "found by code whether or not the account is switched on");
        assertFalse(s.contains("findAllActive"));
        assertTrue(s.contains("PositionReportRules.isProfitAndLoss("), "P&L opening balances live in retained earnings");
        assertTrue(s.contains("LedgerReportRules.MAX_LINES + 1"), "one more than the cap, to know there are more");
    }

    @Test void reportsShowSwitchedOffAccountsSoTheirHistoryDoesNotVanish() throws IOException {
        String s = read("application/internal/AccountingService.java");
        int pl = s.indexOf("public FinancialReportResponse getProfitAndLoss(");
        assertTrue(pl >= 0);
        String body = s.substring(pl, pl + 1500);
        assertTrue(body.contains("findAllIncludingInactive"));
        assertFalse(body.contains("findAllActive"));
        assertTrue(s.contains("typeById") && s.contains("accountRepo.findAllIncludingInactive(tenantId).forEach(a -> typeById.put"));
    }

    @Test void theComparativeIsTwoOrdinaryReportsAndTheDatesAreChecked() throws IOException {
        String s = read("application/internal/AccountingService.java");
        int at = s.indexOf("public ComparativeReportResponse getProfitAndLossComparative(");
        assertTrue(at >= 0);
        String body = s.substring(at, at + 900);
        assertTrue(body.indexOf("ReportPeriodRules.comparisonProblem(") < body.indexOf("getProfitAndLoss(tenantId, from, to)"));
        assertTrue(body.contains("getProfitAndLoss(tenantId, before[0], before[1])"));
    }

    @Test void bothEndpointsNeedReadPermission() throws IOException {
        String c = read("api/AccountingController.java");
        for (String path : new String[]{"/reports/general-ledger", "/reports/profit-and-loss/comparative"}) {
            int at = c.indexOf("@GetMapping(\"" + path + "\")");
            assertTrue(at >= 0, path);
            assertTrue(c.substring(at, at + 140).contains("hasAuthority('ACCOUNTING_READ')"), path);
        }
    }

    @Test void theLimitedLineQueryIsScopedAndOrdered() throws IOException {
        String s = read("application/internal/LedgerAggregates.java");
        assertTrue(s.contains("e.tenant_id = ? AND l.account_id = ?"));
        assertTrue(s.contains("ORDER BY e.entry_date, e.entry_number, l.sort_order"));
        assertTrue(s.contains("ACCOUNT_LINES + \"\"\"\n\n             LIMIT ?"));
    }

    @Test void theMonthlySummaryIsBoundedAndAgingLooksEachCustomerUpOnce() throws IOException {
        String s = read("application/internal/AccountingService.java");
        int m = s.indexOf("public List<MonthlySummaryResponse> getMonthlySummary(");
        String monthly = s.substring(m, m + 600);
        assertTrue(monthly.indexOf("ReportPeriodRules.summaryMonthsProblem(months)") > 0);
        int refuse = monthly.indexOf("throw new IllegalArgumentException(monthsProblem)");
        assertTrue(refuse > 0 && refuse < monthly.indexOf("YearMonth.from(today(tenantId))"));
        int a = s.indexOf("public AgingReportResponse getArAging(");
        String aging = s.substring(a, a + 3200);
        assertTrue(aging.contains("customerNames.computeIfAbsent(inv.customerId()"));
        assertEquals(1, aging.split("crmFacade.findCustomerById", -1).length - 1, "one lookup site, behind the cache");
    }
}
