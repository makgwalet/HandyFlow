package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks: undoing a booked bank line, and the optional balance column of the statement import. */
class UndoBookingWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    private static String method(String text, String signature) {
        int at = text.indexOf(signature);
        assertTrue(at >= 0, "missing: " + signature);
        int next = text.indexOf("\n    @Transactional", at + signature.length());
        return text.substring(at, next < 0 ? text.length() : next);
    }

    @Test void undoDraftsTheReversalThroughTheNormalFourEyesPathNotItsOwn() throws IOException {
        String body = method(read("application/internal/AccountingService.java"), "public UndoBookingResponse undoBooking(");
        assertTrue(body.contains("BankMatchRules.undoBooking("));
        assertTrue(body.contains("reverseJournalEntry(tenantId, journal.getId(), null, userId)"), "drafted, never posted here");
        assertFalse(body.contains("doPost("), "a second person posts the reversal");
        assertTrue(body.indexOf("if (undo.problem() != null) throw new IllegalStateException(undo.problem());") < body.indexOf("reverseJournalEntry("));
        assertTrue(body.contains("BANK_BOOKING_UNDONE"));
    }

    @Test void unmatchingNowKnowsWhetherTheBookedJournalWasReversed() throws IOException {
        String s = read("application/internal/AccountingService.java");
        String body = method(s, "public BankTransactionResponse unreconcileTransaction(");
        assertTrue(body.contains("\"REVERSED\".equals(linkedJournalStatus(tenantId, tx))"));
        String del = method(s, "public BankAccountResponse deleteBankTransaction(");
        assertTrue(del.contains("\"REVERSED\".equals(linkedJournalStatus(tenantId, tx))"));
    }

    @Test void theEndpointNeedsManageAndReturnsTheServersSentence() throws IOException {
        String c = read("api/AccountingController.java");
        int at = c.indexOf("@PostMapping(\"/bank-accounts/{id}/transactions/{txId}/undo-booking\")");
        assertTrue(at >= 0);
        assertTrue(c.substring(at, at + 200).contains("hasAuthority('ACCOUNTING_MANAGE')"));
        assertTrue(c.contains("ApiResponse.success(r.message(), r)"));
    }

    @Test void theImportChecksTheStatementBalanceAfterTheBalancesAreRestated() throws IOException {
        String body = method(read("application/internal/AccountingService.java"), "public ImportBankTransactionsResponse importBankTransactions(");
        int restate = body.indexOf("restateBalances(tenantId, bank, runningBalance)");
        int check = body.indexOf("bankBalances.balancesAfter(");
        assertTrue(restate >= 0 && check > restate, "compare with the restated balances, not the provisional ones");
        assertTrue(body.contains("BankStatementRules.parseBalance(cols.get(4))"));
        assertTrue(body.contains("BankStatementRules.mismatch(statementRows.get(id), statement, books.get(id))"));
        assertTrue(body.contains("errors, runningBalance, warnings)"));
        assertTrue(body.contains("if (cols.size() < 4)"), "four columns are still enough");
    }

    @Test void theBalanceLookupIsScopedToTheCompanyAndAccount() throws IOException {
        String b = read("application/internal/BankBalances.java");
        assertTrue(b.contains("WHERE tenant_id = ? AND bank_account_id = ? AND id = ANY (?)"));
    }
}
