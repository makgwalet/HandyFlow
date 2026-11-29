package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: the chart of accounts can be edited and switched off only through the rules. */
class AccountAdminWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    private static String method(String text, String signature) {
        int at = text.indexOf(signature);
        assertTrue(at >= 0, "missing: " + signature);
        int next = text.indexOf("\n    @Transactional", at + signature.length());
        return text.substring(at, next < 0 ? text.length() : next);
    }

    @Test void editChecksTheRulesBeforeWriting() throws IOException {
        String body = method(read("application/internal/AccountAdminService.java"), "public AccountResponse update(");
        int rule = body.indexOf("AccountRules.editProblem(");
        int refuse = body.indexOf("if (problem != null) throw new IllegalArgumentException(problem);");
        int write = body.indexOf("a.edit(");
        assertTrue(rule >= 0 && refuse > rule && write > refuse, "rule, then refusal, then the change");
        assertTrue(body.contains("counts.lines() > 0"), "any journal line, draft or posted, stops a type change");
        assertTrue(body.contains("ACCOUNT_EDITED"));
    }

    @Test void switchingOffChecksBalanceDraftsAndBankLinks() throws IOException {
        String body = method(read("application/internal/AccountAdminService.java"), "public AccountResponse deactivate(");
        assertTrue(body.contains("AccountRules.deactivateProblem(a.isSystem(), a.isActive(), balance, lineCounts(tenantId, id).drafts(), onBank)"));
        assertTrue(body.indexOf("if (problem != null) throw new IllegalStateException(problem);") < body.indexOf("a.setActive(false)"));
        assertTrue(body.contains("LedgerAggregates.BEGINNING, FOREVER"), "every posting counts, including future-dated ones");
        assertTrue(body.contains("nz(a.getOpeningBalance())"), "the opening balance counts too");
    }

    @Test void theLookupsAreScopedToTheCompany() throws IOException {
        String s = read("application/internal/AccountAdminService.java");
        assertTrue(s.contains("WHERE e.tenant_id = ? AND l.account_id = ? AND e.deleted_at IS NULL"));
        assertTrue(s.contains("WHERE tenant_id = ? AND account_id = ? AND active = true AND deleted_at IS NULL"));
        assertTrue(s.contains("accounts.findByTenantAndId(tenantId, id)"));
    }

    @Test void balancesIncludeSwitchedOffAccounts() throws IOException {
        String body = method(read("application/internal/AccountAdminService.java"), "public List<AccountBalanceResponse> balances(");
        assertTrue(body.contains("accounts.findAllIncludingInactive(tenantId)"));
    }

    @Test void theEndpointsNeedAdmin() throws IOException {
        String c = read("api/AccountingController.java");
        for (String m : new String[]{"@PutMapping(\"/accounts/{id}\")", "@PostMapping(\"/accounts/{id}/deactivate\")", "@PostMapping(\"/accounts/{id}/activate\")"}) {
            int at = c.indexOf(m);
            assertTrue(at >= 0, m);
            assertTrue(c.substring(at, at + 120).contains("hasAuthority('ACCOUNTING_ADMIN')"), m);
        }
        int at = c.indexOf("@GetMapping(\"/accounts/balances\")");
        assertTrue(c.substring(at, at + 120).contains("hasAuthority('ACCOUNTING_READ')"));
    }

    @Test void creatingAnAccountUsesTheSameRulesAndSeesSwitchedOffCodes() throws IOException {
        String body = method(read("application/internal/AccountingService.java"), "public AccountResponse createAccount(");
        assertTrue(body.contains("AccountRules.codeProblem(req.accountCode())"));
        assertTrue(body.contains("accountRepo.findAllIncludingInactive(tenantId)"));
        assertFalse(body.contains("accountRepo.findAllActive(tenantId)"));
    }
}
