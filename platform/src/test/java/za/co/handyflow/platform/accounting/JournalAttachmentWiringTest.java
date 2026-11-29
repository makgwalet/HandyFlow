package za.co.handyflow.platform.accounting;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source checks on how journal attachments are wired (no Spring context needed). */
class JournalAttachmentWiringTest {

    private static String read(String p) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/accounting/" + p));
    }

    @Test void everyLookupIsScopedToTheCompanyAndTheJournal() throws Exception {
        String repo = read("domain/repository/AccJournalAttachmentRepository.java");
        assertEquals(3, repo.split("a\\.tenantId = :tenantId", -1).length - 1);
        assertEquals(3, repo.split("a\\.journalId = :journalId", -1).length - 1);
        assertEquals(3, repo.split("a\\.deletedAt IS NULL", -1).length - 1);
    }

    @Test void theServiceChecksTheJournalBelongsToTheCompanyBeforeEveryAction() throws Exception {
        String s = read("application/internal/JournalAttachmentService.java");
        assertTrue(s.contains("journalRepo.findActiveById(tenantId, id)"));
        assertEquals(4, s.split("journal\\(tenantId, journalId\\)", -1).length - 1);
    }

    @Test void postedJournalsKeepTheirDocumentsButStillAcceptNewOnes() throws Exception {
        String s = read("application/internal/JournalAttachmentService.java");
        assertTrue(s.contains("JournalAttachmentRules.removeProblem(entry.getStatus())"));
        int add = s.indexOf("public JournalAttachmentResponse add(");
        int next = s.indexOf("@Transactional", add);
        assertFalse(s.substring(add, next).contains("getStatus"), "adding must not depend on the status");
    }

    @Test void removalIsAMarkNotADelete() throws Exception {
        String s = read("application/internal/JournalAttachmentService.java");
        assertTrue(s.contains("a.markRemoved()"));
        assertFalse(s.contains("fileStorage.delete"));
        assertFalse(s.contains("attachmentRepo.delete"));
    }

    @Test void endpointsUseReadForListAndDownloadAndManageForChanges() throws Exception {
        String c = read("api/AccountingController.java");
        assertTrue(c.matches("(?s).*@GetMapping\\(\"/journal-entries/\\{id\\}/attachments\"\\)\\s*@PreAuthorize\\(\"hasAuthority\\('ACCOUNTING_READ'\\)\"\\).*"));
        assertTrue(c.matches("(?s).*@GetMapping\\(\"/journal-entries/\\{id\\}/attachments/\\{attachmentId\\}/download\"\\)\\s*@PreAuthorize\\(\"hasAuthority\\('ACCOUNTING_READ'\\)\"\\).*"));
        assertTrue(c.matches("(?s).*@PostMapping\\(value = \"/journal-entries/\\{id\\}/attachments\", consumes = \"multipart/form-data\"\\)\\s*@PreAuthorize\\(\"hasAuthority\\('ACCOUNTING_MANAGE'\\)\"\\).*"));
        assertTrue(c.matches("(?s).*@DeleteMapping\\(\"/journal-entries/\\{id\\}/attachments/\\{attachmentId\\}\"\\)\\s*@PreAuthorize\\(\"hasAuthority\\('ACCOUNTING_MANAGE'\\)\"\\).*"));
        assertTrue(c.contains("\"X-Content-Type-Options\", \"nosniff\""));
        assertTrue(c.contains("attachment; filename="));
    }

    @Test void theTableExistsWithItsIndex() throws Exception {
        String sql = Files.readString(Path.of("src/main/resources/db/migration/V983__journal_attachments.sql"));
        assertTrue(sql.contains("CREATE TABLE IF NOT EXISTS acc_journal_attachments"));
        assertTrue(sql.contains("REFERENCES acc_journal_entries(id)"));
        assertTrue(sql.contains("deleted_at"));
    }
}
