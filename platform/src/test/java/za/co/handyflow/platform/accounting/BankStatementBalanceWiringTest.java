package za.co.handyflow.platform.accounting;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks: the bank's own balance is kept, used for the statement balance, and checked line to line. */
class BankStatementBalanceWiringTest {
    private static String read(String p) throws Exception { return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/" + p)); }

    @Test void theImportKeepsTheBanksBalanceAndChecksTheChainWithoutRejecting() throws Exception {
        String s = read("application/internal/AccountingService.java");
        assertTrue(s.contains("tx.setBankBalance(bankBalance);"));
        assertTrue(s.contains("BankStatementRules.continuityBreaks(chain)"));
        // the chain is built before the duplicate check so a skipped line still counts
        assertTrue(s.indexOf("chain.add(new BankStatementRules.ChainRow") < s.indexOf("bankTxRepo.existsDuplicate(tenantId, bankAccountId, date, amount, description)"));
        // the chain check only adds warnings
        assertTrue(s.contains("warnings.addAll(BankStatementRules.listed(BankStatementRules.continuityBreaks(chain)))"));
    }

    @Test void theReconciliationUsesTheBanksBalanceWhenThereIsOne() throws Exception {
        String s = read("application/internal/BankReconciliationService.java");
        assertTrue(s.contains("BankStatementRules.statementBalance(latest.get(0).getBankBalance(), latest.get(0).getBalanceAfter())"));
    }

    @Test void theColumnExistsAndIsMapped() throws Exception {
        assertTrue(Files.readString(Path.of("src/main/resources/db/migration/V984__bank_statement_balance.sql")).contains("bank_balance NUMERIC(15,2)"));
        assertTrue(read("domain/model/AccBankTransaction.java").contains("@Column(name = \"bank_balance\")"));
    }
}
