package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks for opening balances and the financial year (audit finding 1.5). Run from the platform folder. */
class SetupWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/accounting");

    private static String read(String relative) throws IOException { return Files.readString(ROOT.resolve(relative)); }

    private static String method(String source, String signature, String endMarker) {
        int start = source.indexOf(signature);
        assertTrue(start >= 0, "missing " + signature);
        int end = source.indexOf(endMarker, start + signature.length());
        assertTrue(end > start, "no end for " + signature);
        return source.substring(start, end);
    }

    @Test void theTakeOnIsCheckedByTheRulesThenPostedOnceUnderAStableKey() throws IOException {
        String src = read("application/internal/AccountingSetupService.java");
        String body = method(src, "public JournalEntryResponse takeOn(", "public AccountingSetupResponse setBankOpening(");
        assertTrue(body.contains("TakeOnRules.problem("));
        assertTrue(body.contains("throw new IllegalArgumentException(problem)"), "a bad take-on is a 400");
        assertTrue(body.contains("accountingService.postOnce(tenantId, takeOnKey(tenantId)"), "one journal, however often it is submitted");
        assertTrue(body.contains("periodLock.lockedThrough(tenantId)"));
        assertTrue(body.contains("findEarliestEntryDate"));
        assertTrue(body.indexOf("TakeOnRules.problem(") < body.indexOf("postOnce("), "check before posting");
        assertTrue(body.contains("setGoLiveDate"));
    }

    @Test void theBankOpeningBalanceIsRefusedOnceLinesOrSignOffExist() throws IOException {
        String body = method(read("application/internal/AccountingSetupService.java"), "public AccountingSetupResponse setBankOpening(", "private static BigDecimal zeroIfNull");
        assertTrue(body.contains("BankOpeningRules.problem("));
        assertTrue(body.contains("txRepo.countByBankAccount("));
        assertTrue(body.contains("recRepo.signedOffThrough("));
        assertTrue(body.indexOf("BankOpeningRules.problem(") < body.indexOf("bank.setOpening("));
    }

    @Test void theReconciliationStartsFromTheOpeningBalanceWhenThereAreNoLines() throws IOException {
        String src = read("application/internal/BankReconciliationService.java");
        assertTrue(src.contains("bank.getOpeningBalance()"));
        assertTrue(src.contains("latest.isEmpty() ? opening"));
    }

    @Test void reportsDefaultTheirYearStartFromTheSettings() throws IOException {
        String svc = read("application/internal/AccountingService.java");
        assertTrue(svc.contains("private AccountingSettings settings;"), "field-injected: the constructor stays as it was");
        assertTrue(method(svc, "public FinancialReportResponse getBalanceSheet(", "private PositionReportRules.Position position(").contains("from = financialYearStart(tenantId, from, to);"));
        assertTrue(method(svc, "public FinancialReportResponse getTrialBalance(", "public FinancialReportResponse getBalanceSheet(").contains("from = financialYearStart(tenantId, from, to);"));
        String ctl = read("api/AccountingController.java");
        assertTrue(method(ctl, "getTrialBalance(", "accountingService.getTrialBalance(").contains("@RequestParam(required = false)"));
        assertTrue(method(ctl, "getBalanceSheet(", "accountingService.getBalanceSheet(").contains("@RequestParam(required = false)"));
    }

    @Test void onlyAnAdministratorCanChangeTheSetup() throws IOException {
        String ctl = read("api/AccountingSetupController.java");
        assertEquals(3, ctl.split("hasAuthority\\('ACCOUNTING_ADMIN'\\)", -1).length - 1);
        assertEquals(1, ctl.split("hasAuthority\\('ACCOUNTING_READ'\\)", -1).length - 1);
    }

    @Test void theMigrationAddsTheSettingsTableAndTheBankColumns() throws IOException {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V980__accounting_setup.sql"));
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS acc_settings"));
        assertTrue(sql.contains("BETWEEN 1 AND 12"));
        assertTrue(sql.contains("opening_balance      NUMERIC(15,2) NOT NULL DEFAULT 0"));
    }
}
