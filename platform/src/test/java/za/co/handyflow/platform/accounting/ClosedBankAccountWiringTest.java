package za.co.handyflow.platform.accounting;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.accounting.domain.rules.BankAccountRules;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** A closed bank account takes no new payments, receipts or refunds from invoicing or accounts payable. */
class ClosedBankAccountWiringTest {

    private static final String P = "src/main/java/za/co/handyflow/platform/";

    private static String read(String p) throws IOException { return Files.readString(Path.of(P + p)); }

    private static int count(String s, String n) { int c = 0, i = 0; while ((i = s.indexOf(n, i)) >= 0) { c++; i += n.length(); } return c; }

    @Test void rule_saysWhyAndOnlyWhenSomethingIsWrong() {
        assertNull(BankAccountRules.postingTargetProblem(true, true, true, "x"));
        assertTrue(BankAccountRules.postingTargetProblem(true, false, true, "x").contains("closed"));
        assertTrue(BankAccountRules.postingTargetProblem(false, false, false, "x").contains("missing"));
        assertTrue(BankAccountRules.postingTargetProblem(true, true, false, "x").contains("not linked"));
    }

    @Test void invoicingPaymentReceiptAndRefundPostingsCheckTheAccountIsOpen() throws IOException {
        String s = read("accounting/application/internal/InvoicingAccountingEventHandler.java");
        assertEquals(3, count(s, "BankAccountRules.postingTargetProblem("));
        assertEquals(3, count(s, "bankAccount.isActive()"));
    }

    @Test void apPaymentsOnlyResolveAnOpenBankAccountOfThisCompany() throws IOException {
        String s = read("ap/application/internal/ApService.java");
        assertTrue(s.contains("WHERE id = ? AND tenant_id = ? AND active = true AND deleted_at IS NULL"));
        assertTrue(s.contains("findBankAccountGL(tenantId, bankAccountId)"));
    }

    @Test void theFacadeIgnoresClosedAccounts() throws IOException {
        String s = read("accounting/application/internal/AccountingService.java");
        int i = s.indexOf("A closed bank account takes no new postings from other modules.");
        assertTrue(i > 0);
        assertTrue(s.indexOf(".filter(AccBankAccount::isActive)", i) > i);
    }
}
