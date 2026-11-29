package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Source-scan checks for the ledger and bank integrity items of audit section 2: journal numbering, statement line
 * validation, date-ordered balances, deleting a wrong line, and consistent journal types. Run from the platform folder.
 */
class LedgerIntegrityWiringTest {

    private static final Path MAIN = Path.of("src/main/java/za/co/handyflow/platform/accounting");
    private static final Path MIGRATIONS = Path.of("src/main/resources/db/migration");

    private static String read(String relative) throws IOException { return Files.readString(MAIN.resolve(relative)); }
    private static final String SERVICE = "application/internal/AccountingService.java";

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

    // ── journal numbers ─────────────────────────────────────────────────────────

    @Test void theNumberCounterJoinsTheJournalsTransactionSoARefusedJournalGivesItsNumberBack() throws IOException {
        String g = read("application/internal/JournalNumberGenerator.java");
        assertFalse(g.contains("@Transactional(propagation = Propagation.REQUIRES_NEW)"), "REQUIRES_NEW burns a number on every refusal");
        assertTrue(g.contains("public String next(TenantId tenantId, LocalDate entryDate)"));
        assertTrue(g.contains("JournalNumberRules.yearOf(entryDate)"), "the year of the journal's own date");
        assertFalse(Pattern.compile("(?<![A-Za-z])REQUIRES_NEW(?![A-Za-z])").matcher(g.replaceAll("(?s)/\\*.*?\\*/", "")).find(),
                "no REQUIRES_NEW outside the explanation");
    }

    @Test void everyJournalIsNumberedByItsOwnDate() throws IOException {
        String s = read(SERVICE);
        assertTrue(s.contains("numberGen.next(tenantId, req.entryDate())"));
        assertTrue(s.contains("numberGen.next(tenantId, date)"), "a reversal takes its own date");
        assertFalse(s.contains("numberGen.next(tenantId)"), "no number taken from today's date");
    }

    @Test void thePostingServiceStillRunsEachPostInATransactionOfItsOwn() throws IOException {
        // The counter now rolls back with the post, so a failed post must roll back as a unit and be recorded outside it.
        String p = read("application/internal/LedgerPostingService.java");
        assertTrue(p.contains("PROPAGATION_REQUIRES_NEW"));
        assertTrue(p.contains("separately.execute("));
    }

    // ── statement lines ─────────────────────────────────────────────────────────

    @Test void aManualLineMustBeCreditOrDebitAndWholeCents() throws IOException {
        String body = method(read(SERVICE), "public BankAccountResponse addTransaction(");
        assertTrue(body.contains("BankLineRules.addProblem(req.transactionType(), req.amount())"));
        assertTrue(body.contains("BankLineRules.normaliseType(req.transactionType())"), "the type is stored in its one spelling");
        assertFalse(body.contains("\"CREDIT\".equals(req.transactionType())"), "anything that is not CREDIT must not be a debit");
        assertTrue(body.contains("restateBalances("), "balances are put in date order");
    }

    @Test void theImportPutsEveryBalanceInDateOrderOnceAfterTheLoop() throws IOException {
        String body = method(read(SERVICE), "public ImportBankTransactionsResponse importBankTransactions(");
        assertEquals(1, count(body, "restateBalances("), "once for the whole file");
        assertTrue(body.indexOf("restateBalances(") > body.indexOf("for (int i = 1;"), "after the loop");
        assertTrue(body.contains("BankLineRules.amountProblem(amount)"), "an imported amount in whole cents");
        assertFalse(body.contains("bank.updateBalance(runningBalance)"), "the bank balance is the restated closing figure");
    }

    @Test void restatingFlushesFirstThenRecomputesInTheDatabase() throws IOException {
        String s = read(SERVICE);
        String body = method(s, "private BigDecimal restateBalances(");
        int flush = body.indexOf("bankTxRepo.flush()"), recompute = body.indexOf("bankBalances.recompute(");
        assertTrue(flush >= 0 && recompute > flush, "the new or deleted line must be visible to the SQL");
        assertTrue(body.contains("bank.getOpeningBalance()"), "the statement starts from the opening balance");
        assertTrue(body.contains("bank.updateBalance(closing)"));
    }

    @Test void theRecomputeOrdersByDateThenEntryAndOnlyTouchesOneCompanysAccount() throws IOException {
        String b = read("application/internal/BankBalances.java");
        assertTrue(b.contains("OVER (ORDER BY transaction_date, created_at, line_seq"));
        assertEquals(3, count(b, "tenant_id = ? AND bank_account_id = ?"), "recompute, closing and the balance lookup are each scoped to the company and the account");
        String repo = read("domain/repository/AccBankTransactionRepository.java");
        assertTrue(repo.contains("ORDER BY t.transactionDate DESC, t.createdAt DESC, t.lineSeq DESC"),
                "the reconciliation's last line follows the same order");
        assertTrue(read("domain/model/AccBankTransaction.java").contains("name = \"line_seq\", insertable = false, updatable = false"));
    }

    // ── deleting a wrongly imported line ────────────────────────────────────────

    @Test void aStatementLineCanBeDeletedOnlyThroughTheRulesAndIsAudited() throws IOException {
        String body = method(read(SERVICE), "public BankAccountResponse deleteBankTransaction(");
        assertTrue(body.contains("bankAccountRepo.findActiveById(tenantId, bankAccountId)"), "the account is the company's");
        assertTrue(body.contains(".filter(t -> t.getBankAccountId().equals(bankAccountId))"), "the line belongs to that account");
        assertTrue(body.contains("BankLineRules.deleteProblem("));
        assertTrue(body.contains("bankRecRepo.signedOffThrough(tenantId, bankAccountId)"));
        int refuse = body.indexOf("if (problem != null) throw new IllegalStateException(problem);");
        assertTrue(refuse > body.indexOf("deleteProblem("), "a problem found by the rules must stop the delete");
        assertTrue(refuse < body.indexOf("bankTxRepo.delete("), "checked before anything is deleted");
        assertTrue(body.contains("restateBalances("), "the balances after it are put right");
        assertTrue(body.contains("\"BANK_LINE_DELETED\""), "who deleted what");
    }

    @Test void theDeleteEndpointNeedsTheManagePermission() throws IOException {
        String c = read("api/AccountingController.java");
        int at = c.indexOf("@DeleteMapping(\"/bank-accounts/{id}/transactions/{txId}\")");
        assertTrue(at >= 0, "no delete endpoint");
        String next = c.substring(at, c.indexOf("public ResponseEntity", at));
        assertTrue(next.contains("hasAuthority('ACCOUNTING_MANAGE')"));
        assertTrue(c.contains("accountingService.deleteBankTransaction("));
    }

    @Test void theLineResponseSaysHowItWasMatchedSoTheScreenKnowsWhatCanBeUndone() throws IOException {
        assertTrue(read("dto/BankTransactionResponse.java").contains("String     reconcileKind"));
        assertTrue(method(read(SERVICE), "private BankTransactionResponse toBankTransactionResponse(").contains("t.getReconcileKind()"));
    }

    // ── journal types ───────────────────────────────────────────────────────────

    @Test void invoicesAndBankBookingsAreNotTypedManual() throws IOException {
        String handler = read("application/internal/InvoicingAccountingEventHandler.java");
        assertFalse(handler.contains("\"MANUAL\""), "the invoicing postings carry the type of what they are");
        assertTrue(handler.contains("event.invoiceNumber(), \"INVOICE\", lines)"));
        assertTrue(handler.contains("event.creditNoteNumber(), \"INVOICE\", lines)"));
        assertTrue(count(handler, "\"PAYMENT\"") >= 3, "payments, receipts and refunds stay PAYMENT");
        String s = read(SERVICE);
        assertTrue(s.contains("tx.getTransactionDate(), description, tx.getReference(), \"BANK\", lines)"));
    }

    @Test void everyTypeTheLedgerPostsIsOneTheDatabaseAndTheTagRulesKnow() throws IOException {
        String rules = read("domain/rules/JournalInputRules.java");
        Matcher m = Pattern.compile("Set\\.of\\(([^)]*)\\)").matcher(rules.substring(rules.indexOf("ENTRY_TYPES")));
        assertTrue(m.find());
        String allowed = m.group(1);
        for (String type : new String[]{"INVOICE", "BANK", "PAYMENT", "ADJUSTMENT", "MANUAL"})
            assertTrue(allowed.contains("\"" + type + "\""), type);
    }

    // ── the migration ───────────────────────────────────────────────────────────

    @Test void theMigrationNumbersLinesRestatesBalancesAndRetagsOldJournals() throws IOException {
        String m = Files.readString(MIGRATIONS.resolve("V981__ledger_integrity.sql"));
        assertTrue(m.contains("ADD COLUMN IF NOT EXISTS line_seq BIGINT GENERATED ALWAYS AS IDENTITY"));
        assertTrue(m.contains("ORDER BY tx.transaction_date, tx.created_at, tx.line_seq"));
        assertTrue(m.contains("source_key LIKE 'invoicing:invoice-issued:%'"));
        assertTrue(m.contains("reconcile_kind IN ('NEW_JOURNAL', 'RULE')"));
        assertEquals(2, count(m, "entry_type = 'MANUAL'"), "only journals typed MANUAL are touched");
        assertFalse(m.toUpperCase().contains("DELETE FROM"));
    }

    private static int count(String text, String part) {
        int n = 0, at = 0;
        while ((at = text.indexOf(part, at)) >= 0) { n++; at += part.length(); }
        return n;
    }
}
