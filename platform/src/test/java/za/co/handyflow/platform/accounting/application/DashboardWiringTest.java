package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: the dashboard figures come from the posted ledger for this company only. */
class DashboardWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    @Test void figuresComeFromTheLedgerAsAtTheBusinessDate() throws IOException {
        String s = read("application/internal/DashboardService.java");
        assertTrue(s.contains("clock.today(tenantId)"));
        assertTrue(s.contains("settings.financialYearStart(tenantId, today)"));
        assertTrue(s.contains("aggregates.sumsByAccount(tenant, yearStart, today)"), "profit is this financial year only");
        assertTrue(s.contains("aggregates.sumsByAccount(tenant, LedgerAggregates.BEGINNING, today)"), "balances are everything to date");
        assertTrue(s.contains("findAllIncludingInactive"), "a switched-off account's balance still counts");
        assertTrue(s.contains("RECEIVABLE = \"1100\", VAT_OUTPUT = \"2100\", VAT_INPUT = \"1300\""));
    }

    @Test void draftCountIsScopedAndExcludesDeleted() throws IOException {
        String s = read("application/internal/DashboardService.java");
        assertTrue(s.contains("WHERE tenant_id = ? AND status = 'DRAFT' AND deleted_at IS NULL"));
    }

    @Test void bankBalancesComeFromTheLinkedLedgerAccountOfActiveBankAccounts() throws IOException {
        String s = read("application/internal/DashboardService.java");
        assertTrue(s.contains("bankAccounts.findAllActive(tenantId)"));
        assertTrue(s.contains("balanceById.getOrDefault(b.getAccountId()"));
    }

    @Test void endpointNeedsReadPermission() throws IOException {
        String c = read("api/AccountingController.java");
        int at = c.indexOf("@GetMapping(\"/dashboard/position\")");
        assertTrue(at >= 0);
        assertTrue(c.substring(at, at + 140).contains("hasAuthority('ACCOUNTING_READ')"));
    }
}
