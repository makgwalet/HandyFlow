package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: the reconciliation uses the same two figures the dashboard and the aging report show. */
class SubLedgerWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    @Test void ledgerSideIsAccount1100IncludingItsOpeningBalanceAsAtTheBusinessDate() throws IOException {
        String s = read("application/internal/SubLedgerService.java");
        assertTrue(s.contains("RECEIVABLE = \"1100\""));
        assertTrue(s.contains("clock.today(tenantId)"));
        assertTrue(s.contains("sumsByAccount(tenantId.getValue(), LedgerAggregates.BEGINNING, today)"));
        assertTrue(s.contains("ledger = nz(ar.getOpeningBalance())"));
    }

    @Test void invoiceSideIsTheAgingTotal() throws IOException {
        assertTrue(read("application/internal/SubLedgerService.java").contains("accountingService.getArAging(tenantId).total()"));
    }

    @Test void endpointNeedsReadPermission() throws IOException {
        String c = read("api/AccountingController.java");
        int at = c.indexOf("@GetMapping(\"/reports/ar-reconciliation\")");
        assertTrue(at >= 0);
        assertTrue(c.substring(at, at + 140).contains("hasAuthority('ACCOUNTING_READ')"));
    }
}
