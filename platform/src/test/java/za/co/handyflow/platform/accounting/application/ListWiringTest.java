package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source-scan checks for the journal and bank-line search and paging (audit finding 1.9). Run from the platform folder. */
class ListWiringTest {

    private static final Path ROOT = Path.of("src/main/java/za/co/handyflow/platform/accounting");

    private static String read(String relative) throws IOException { return Files.readString(ROOT.resolve(relative)); }

    private static String method(String source, String signature, String endMarker) {
        int start = source.indexOf(signature);
        assertTrue(start >= 0, "missing " + signature);
        int end = source.indexOf(endMarker, start + signature.length());
        assertTrue(end > start, "no end for " + signature);
        return source.substring(start, end);
    }

    @Test void theJournalQueryFiltersOnDatesTextAndAccountWithoutNullDates() throws IOException {
        String repo = read("domain/repository/AccJournalEntryRepository.java");
        String q = method(repo, "Page<AccJournalEntry> findFiltered(", ";");
        String query = repo.substring(repo.indexOf("SELECT e FROM AccJournalEntry e\n        WHERE e.tenantId = :#{#tenantId.value} AND e.deletedAt IS NULL\n        AND (:status IS NULL OR e.status = :status)\n        AND e.entryDate >="));
        assertTrue(query.contains("e.entryDate >= :from AND e.entryDate <= :to"));
        assertFalse(query.contains(":from IS NULL"), "a null date parameter is a data-type problem on PostgreSQL");
        assertTrue(query.contains("LIKE :q ESCAPE '!'"));
        assertTrue(query.contains(":anyAccount = true OR EXISTS"));
        assertTrue(q.contains("boolean anyAccount, UUID accountId, Pageable pageable"));
        assertTrue(query.contains("e.tenantId = :#{#tenantId.value}"), "always this company only");
    }

    @Test void theBankLineQueryIsScopedToTheBankAccountAndItsCompany() throws IOException {
        String repo = read("domain/repository/AccBankTransactionRepository.java");
        String query = repo.substring(repo.indexOf("AND t.transactionDate >= :from AND t.transactionDate <= :to") - 200);
        assertTrue(query.contains("t.tenantId = :#{#tenantId.value} AND t.bankAccountId = :bankAccountId"));
        assertTrue(query.contains(":anyState = true OR t.reconciled = :reconciled"));
        assertTrue(query.contains("ESCAPE '!'"));
    }

    @Test void theServiceUsesTheRulesAndAFixedSortAndCapsThePageSize() throws IOException {
        String svc = read("application/internal/AccountingService.java");
        String journals = method(svc, "public Page<JournalEntryResponse> searchJournalEntries(", "public JournalEntryResponse createJournalEntry(");
        assertTrue(journals.contains("ListFilterRules.dateProblem(from, to)"));
        assertTrue(journals.contains("throw new IllegalArgumentException(dateProblem)"), "a backwards range is a 400");
        assertTrue(journals.contains("ListFilterRules.pageSize(size)"));
        assertTrue(journals.contains("Sort.by(Sort.Direction.DESC, \"entryDate\")"), "the sort is fixed, not taken from the request");
        assertTrue(journals.contains("ListFilterRules.likePattern(q)"));
        String bank = method(svc, "public Page<BankTransactionResponse> searchBankTransactions(", "// ── Bank statement import");
        assertTrue(bank.contains("findActiveById(tenantId, bankAccountId)"), "the bank account must be this company's");
        assertTrue(bank.contains("ListFilterRules.reconciledFilter(reconciled)"));
        assertTrue(bank.contains("ListFilterRules.pageSize(size)"));
    }

    @Test void theControllerPassesTheFiltersAndDefaultsToTwentyFive() throws IOException {
        String ctl = read("api/AccountingController.java");
        String journals = method(ctl, "getJournalEntries(", "@PostMapping(\"/journal-entries\")");
        for (String p : new String[]{"LocalDate from", "LocalDate to", "String q", "UUID accountId", "int page", "int size"})
            assertTrue(journals.contains(p), p);
        assertTrue(journals.contains("@RequestParam(defaultValue = \"25\") int size"));
        assertTrue(journals.contains("searchJournalEntries("));
        String bank = method(ctl, "getBankTransactions(", "@PostMapping(\"/bank-accounts/{id}/transactions\")");
        assertTrue(bank.contains("String reconciled"));
        assertTrue(bank.contains("searchBankTransactions("));
    }
}
