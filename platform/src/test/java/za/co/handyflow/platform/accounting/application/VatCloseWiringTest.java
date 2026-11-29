package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Source-scan checks for closing a VAT period (audit section 2): the close needs an attached VAT201 that agrees with the
 * ledger, a closed period locks the ledger for its dates, and it can be reopened only with a reason. Run from the platform folder.
 */
class VatCloseWiringTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/accounting");
    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");
    private static final String SERVICE = "application/internal/VatReturnService.java";

    private static String read(String relative) throws IOException { return Files.readString(MAIN.resolve(relative)); }

    private static String method(String source, String signature) {
        int start = source.indexOf(signature);
        assertTrue(start >= 0, "missing " + signature);
        int next = source.indexOf("\n    @Transactional", start + signature.length());
        int nextPrivate = source.indexOf("\n    private ", start + signature.length());
        int end = source.length();
        if (next >= 0) end = Math.min(end, next);
        if (nextPrivate >= 0) end = Math.min(end, nextPrivate);
        return source.substring(start, end);
    }

    private static int count(String text, String part) {
        int n = 0, at = 0;
        while ((at = text.indexOf(part, at)) >= 0) { n++; at += part.length(); }
        return n;
    }

    @Test void theOldCloseAndAttachAreGoneFromTheAccountingServiceSoNothingCanSkipTheRules() throws IOException {
        String s = read("application/internal/AccountingService.java");
        assertFalse(s.contains("public VatPeriodResponse closeVatPeriod("));
        assertFalse(s.contains("public VatPeriodResponse attachVat201ToPeriod("));
        String c = read("api/AccountingController.java");
        assertFalse(c.contains("accountingService.closeVatPeriod("));
        assertFalse(c.contains("accountingService.attachVat201ToPeriod("));
        assertTrue(c.contains("vatReturns.close(TenantContext.getTenantIdAsObject(), id, TenantContext.getCurrentUserId())"));
        assertTrue(c.contains("vatReturns.attach(TenantContext.getTenantIdAsObject(), id)"));
    }

    @Test void closingTakesTheRowLockThenChecksEverythingBeforeItCloses() throws IOException {
        String body = method(read(SERVICE), "public VatPeriodResponse close(");
        int lock = body.indexOf("store.lock("), view = body.indexOf("view(tenantId, period"), refuse = body.indexOf("closeProblems().isEmpty()"),
                close = body.indexOf("period.close(by)");
        assertTrue(lock >= 0 && view > lock && refuse > view && close > refuse, "lock, then work out the return, then refuse, then close");
        assertTrue(body.contains("VAT_CLOSE_BLOCKED"));
        assertTrue(body.contains("\"VAT_PERIOD_CLOSED\""), "audited");
    }

    @Test void whatBlocksTheCloseComesFromTheRulesWithTheLedgersFigures() throws IOException {
        String s = read(SERVICE);
        String view = method(s, "private Vat201ReturnResponse view(");
        assertTrue(view.contains("VatClosingRules.closeProblems(facts)"));
        assertTrue(view.contains("period.getVat201AttachedAt() != null"), "attached or not");
        assertTrue(view.contains("period.getOutputVat(), period.getInputVat()"), "what was attached");
        assertTrue(view.contains("ledger.outputVat(), ledger.inputVat()"), "what the ledger has now");
        assertTrue(view.contains("clock.today(tenantId)"), "the tenant's own business day");
        assertTrue(view.contains("built.problems()"), "the return's own problems");
        assertTrue(s.contains("vatRate.ratePercent()"), "the standard rate comes from the one place that has it");
    }

    @Test void theLedgerFiguresAreTheVatAccountsForTheWholePeriodAndNothingElse() throws IOException {
        String l = method(read(SERVICE), "private VatReturnRules.Result ledger(");
        assertTrue(l.contains("accounts.findAllIncludingInactive(tenantId)"));
        assertTrue(l.contains("aggregates.sumsByAccount(tenantId.getValue(), period.getPeriodStart(), period.getPeriodEnd())"));
        String d = method(read(SERVICE), "private long draftJournals(");
        assertTrue(d.contains("status = 'DRAFT' AND deleted_at IS NULL AND entry_date BETWEEN ? AND ?"));
        assertTrue(d.contains("tenant_id = ?"));
    }

    @Test void attachingIsRefusedWhileTheReturnHasProblemsAndRecordsWhatWasAttached() throws IOException {
        String body = method(read(SERVICE), "public VatPeriodResponse attach(");
        assertTrue(body.indexOf("store.lock(") < body.indexOf("load("));
        assertTrue(body.contains("requireOpen(period"));
        int refuse = body.indexOf("if (!built.problems().isEmpty()) throw"), attach = body.indexOf("period.attachVat201Result(");
        assertTrue(refuse > 0 && attach > refuse, "problems stop the attach");
        assertTrue(body.contains("period.attachVat201Result(ledger.outputVat(), ledger.inputVat())"), "the ledger's totals are what the close compares with");
        assertTrue(body.contains("period.markAttached()"));
        assertTrue(body.contains("store.saveSnapshot("), "the return as it was is kept");
    }

    @Test void changingTheEntriesTakesTheAttachmentOffSoItMustBeCheckedAgain() throws IOException {
        String body = method(read(SERVICE), "public Vat201ReturnResponse saveEntries(");
        assertTrue(body.contains("requireOpen(period"));
        assertTrue(body.contains("Vat201Rules.entryProblem(entries)"));
        assertTrue(body.contains("period.clearAttachment()"));
        assertTrue(body.contains("store.clearSnapshot("));
    }

    @Test void reopeningNeedsTheRulesAReasonAndIsAudited() throws IOException {
        String body = method(read(SERVICE), "public VatPeriodResponse reopen(");
        int rule = body.indexOf("VatClosingRules.reopenProblem("), act = body.indexOf("period.reopen(by, reason.trim())");
        int refuse = body.indexOf("if (problem != null) throw new HandyFlowException(problem, HttpStatus.CONFLICT, \"VAT_REOPEN_REFUSED\")");
        assertTrue(rule > 0 && refuse > rule && act > refuse, "refused before anything changes");
        assertTrue(body.contains("periods.findOpenPeriod(tenantId)"), "only one period is open at a time");
        assertTrue(body.contains("store.clearSnapshot("));
        assertTrue(body.contains("\"VAT_PERIOD_REOPENED\""));
    }

    @Test void aClosedPeriodRefusesEveryJournalDatedInsideIt() throws IOException {
        String p = read("application/internal/PeriodLockService.java");
        String body = method(p, "public void requireOpen(");
        assertTrue(body.contains("closedVatPeriod(tenantId, entryDate)"));
        assertTrue(body.contains("VatClosingRules.postProblem(entryDate, closed[0], closed[1])"));
        assertTrue(body.contains("\"VAT_PERIOD_CLOSED\""));
        assertTrue(body.indexOf("PERIOD_LOCKED") < body.indexOf("VAT_PERIOD_CLOSED"), "the books' own lock date is checked first");
        assertTrue(p.contains("AND closed_at IS NOT NULL"), "a period closed under the old rules does not lock");
        assertTrue(p.contains("WHERE tenant_id = ? AND status IN ('CLOSED', 'SUBMITTED')"));
        // every journal goes through requireOpen
        String s = read("application/internal/AccountingService.java");
        assertTrue(count(s, "periodLock.requireOpen(") >= 3, "creating, posting and reversing");
    }

    @Test void theEntityRecordsWhoClosedAndWhyItWasReopenedAndReopeningClearsTheAttachment() throws IOException {
        String e = read("domain/model/AccVatPeriod.java");
        String close = e.substring(e.indexOf("public void close(UUID by)"), e.indexOf("public void reopen("));
        assertTrue(close.contains("this.closedAt  = Instant.now()") && close.contains("this.closedBy  = by"));
        String reopen = e.substring(e.indexOf("public void reopen("), e.indexOf("public void markAttached()"));
        assertTrue(reopen.contains("this.status           = \"OPEN\"") && reopen.contains("this.closedAt         = null"));
        assertTrue(reopen.contains("this.vat201AttachedAt = null"), "must be attached afresh");
        assertTrue(reopen.contains("this.reopenReason     = reason"));
    }

    @Test void theEndpointsAreGuardedByTheRightPermissions() throws IOException {
        String c = read("api/AccountingController.java");
        for (String[] e : new String[][]{
                {"@GetMapping(\"/vat-periods/{id}/vat201\")", "ACCOUNTING_READ"},
                {"@PutMapping(\"/vat-periods/{id}/vat201-entries\")", "ACCOUNTING_MANAGE"},
                {"@PostMapping(\"/vat-periods/{id}/attach-vat201\")", "ACCOUNTING_MANAGE"},
                {"@PostMapping(\"/vat-periods/{id}/close\")", "ACCOUNTING_ADMIN"},
                {"@PostMapping(\"/vat-periods/{id}/reopen\")", "ACCOUNTING_PERIOD_REOPEN"}}) {
            int at = c.indexOf(e[0]);
            assertTrue(at >= 0, "no endpoint " + e[0]);
            String head = c.substring(at, c.indexOf("public ResponseEntity", at));
            assertTrue(head.contains("hasAuthority('" + e[1] + "')"), e[0] + " needs " + e[1]);
        }
    }

    @Test void theMigrationAddsWhatTheCloseNeedsAndLocksOnlyPeriodsClosedUnderTheNewRules() throws IOException {
        String m = Files.readString(MIGRATIONS.resolve("V982__vat_period_close.sql"));
        for (String col : new String[]{"vat201_attached_at TIMESTAMP", "vat201_entries     JSONB", "vat201_snapshot    JSONB", "closed_at          TIMESTAMP",
                "closed_by          UUID", "reopened_at        TIMESTAMP", "reopened_by        UUID", "reopen_reason      TEXT"})
            assertTrue(m.contains("ADD COLUMN IF NOT EXISTS " + col), col);
        assertTrue(m.contains("WHERE closed_at IS NOT NULL AND status IN ('CLOSED', 'SUBMITTED')"));
        assertFalse(m.toUpperCase().contains("UPDATE ACC_VAT_PERIODS"), "existing periods are not changed");
        assertFalse(m.toUpperCase().contains("DELETE FROM"));
    }
}
