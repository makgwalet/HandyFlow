package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class UnpostedInvoicesWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";

    @Test void queryIsLimitedToThisCompanyAndLiveInvoicesWithoutAnIssuanceJournal() throws IOException {
        String s = Files.readString(Path.of(BASE + "application/internal/SubLedgerService.java"));
        assertTrue(s.contains("WHERE i.tenant_id = ? AND i.status NOT IN ('DRAFT', 'CANCELLED') AND i.deleted_at IS NULL"));
        assertTrue(s.contains("AND NOT EXISTS (SELECT 1 FROM acc_journal_entries j"));
        assertTrue(s.contains("j.tenant_id = i.tenant_id AND j.deleted_at IS NULL"));
        assertTrue(s.contains("j.source_key = 'invoicing:invoice-issued:' || i.id"));
        assertTrue(s.contains("tenantId.getValue());"));
    }

    @Test void listIsCutAtTheLimitButCountAndTotalCoverEverything() throws IOException {
        String s = Files.readString(Path.of(BASE + "application/internal/SubLedgerService.java"));
        assertTrue(s.contains("all.subList(0, SubLedgerRules.MAX_LISTED)"));
        assertTrue(s.contains("new UnpostedInvoiceResponse(List.copyOf(shown), all.size(), total, all.size() > shown.size(),"));
    }

    @Test void endpointNeedsReadPermission() throws IOException {
        String s = Files.readString(Path.of(BASE + "api/AccountingController.java"));
        int at = s.indexOf("@GetMapping(\"/reports/ar-reconciliation/unposted\")");
        assertTrue(at > 0);
        assertTrue(s.indexOf("@PreAuthorize(\"hasAuthority('ACCOUNTING_READ')\")", at) - at < 80);
    }
}
