package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: bank accounts are edited and closed only through the rules, and a closed one takes no new lines. */
class BankAccountAdminWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    @Test void closeChecksTheRulesBeforeSwitchingOff() throws IOException {
        String s = read("application/internal/BankAccountAdminService.java");
        int at = s.indexOf("public BankAccountResponse close(");
        String body = s.substring(at, s.indexOf("public BankAccountResponse reopen("));
        assertTrue(body.indexOf("BankAccountRules.closeProblem(b.isActive(), unreconciled == null ? 0 : unreconciled, b.getCurrentBalance(), ledger)")
                < body.indexOf("if (problem != null) throw new IllegalStateException(problem);"));
        assertTrue(body.indexOf("if (problem != null) throw") < body.indexOf("b.setActive(false)"));
        assertTrue(body.contains("BANK_ACCOUNT_CLOSED"));
    }

    @Test void theUnreconciledCountIsScopedToTheCompanyAndTheAccount() throws IOException {
        assertTrue(read("application/internal/BankAccountAdminService.java").contains("WHERE tenant_id = ? AND bank_account_id = ? AND reconciled = false"));
    }

    @Test void editChecksTheRulesBeforeWriting() throws IOException {
        String s = read("application/internal/BankAccountAdminService.java");
        int at = s.indexOf("public BankAccountResponse update(");
        String body = s.substring(at, s.indexOf("public BankAccountResponse close("));
        assertTrue(body.indexOf("BankAccountRules.editProblem(") < body.indexOf("b.editDetails("));
        assertTrue(body.contains("BANK_ACCOUNT_EDITED"));
    }

    @Test void aClosedAccountTakesNoNewLinesOrImports() throws IOException {
        String s = read("application/internal/AccountingService.java");
        assertTrue(s.contains("This bank account is closed. Reopen it to add statement lines"));
        assertTrue(s.contains("This bank account is closed. Reopen it to import a statement"));
    }

    @Test void mutationsNeedManagePermissionAndTheListHidesClosedByDefault() throws IOException {
        String c = read("api/AccountingController.java");
        for (String p : new String[]{"@PutMapping(\"/bank-accounts/{id}\")", "@PostMapping(\"/bank-accounts/{id}/close\")", "@PostMapping(\"/bank-accounts/{id}/reopen\")"}) {
            int at = c.indexOf(p);
            assertTrue(at >= 0, p);
            assertTrue(c.substring(at, at + 120).contains("hasAuthority('ACCOUNTING_MANAGE')"), p);
        }
        assertTrue(c.contains("@RequestParam(defaultValue = \"false\") boolean includeClosed"));
    }

    @Test void closeLooksUpTheLinkedLedgerBalanceForThisCompanyOnly() throws IOException {
        String s = read("application/internal/BankAccountAdminService.java");
        assertTrue(s.contains("WHERE a.tenant_id = ? AND a.id = ?"));
        assertTrue(s.contains("WHERE e.tenant_id = ? AND l.account_id = ?"));
        assertTrue(s.contains("e.status IN ('POSTED', 'REVERSED') AND e.deleted_at IS NULL"));
        assertTrue(s.contains("tenantId.getValue(), b.getAccountId(), tenantId.getValue(), b.getAccountId()"));
    }
}
