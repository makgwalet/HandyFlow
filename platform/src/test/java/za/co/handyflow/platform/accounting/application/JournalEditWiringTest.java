package za.co.handyflow.platform.accounting.application;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class JournalEditWiringTest {

    private static final String BASE = "src/main/java/za/co/handyflow/platform/accounting/";
    private static String read(String f) throws IOException { return Files.readString(Path.of(BASE + f)); }

    @Test void newAndEditedJournalsShareOneSetOfChecks() throws IOException {
        String s = read("application/internal/AccountingService.java");
        assertEquals(2, s.split("checkJournalRequest\\(tenantId, req\\);", -1).length - 1);
        int create = s.indexOf("private JournalEntryResponse createJournalEntry(");
        assertTrue(s.indexOf("checkJournalRequest(tenantId, req)", create) > create);
    }

    @Test void editRefusesBeforeChangingAnythingAndChecksBothDates() throws IOException {
        String s = read("application/internal/AccountingService.java");
        int at = s.indexOf("public JournalEntryResponse updateDraft(");
        String body = s.substring(at, s.indexOf("private JournalEntryResponse createJournalEntry(", at));
        int rules = body.indexOf("JournalInputRules.editProblem(");
        int oldDate = body.indexOf("periodLock.requireOpen(tenantId, entry.getEntryDate())");
        int check = body.indexOf("checkJournalRequest(tenantId, req)");
        int replace = body.indexOf("entry.replaceContent(");
        assertTrue(rules > 0 && rules < oldDate && oldDate < check && check < replace, "refuse, check the old and new period, then change");
        assertTrue(body.contains("if (!entry.isBalanced())"));
        assertTrue(body.contains("JOURNAL_DRAFT_EDITED"));
    }

    @Test void theEditorBecomesTheMakerSoTheyCannotPostIt() throws IOException {
        String s = read("domain/model/AccJournalEntry.java");
        assertTrue(s.contains("this.createdBy   = editedBy;"));
        assertTrue(s.contains("orphanRemoval = true"));
        assertTrue(s.contains("if (!\"DRAFT\".equals(status)) throw new IllegalStateException(\"Only a draft can be edited\");"));
    }

    @Test void endpointNeedsManagePermissionAndTakesTheSameBodyAsCreate() throws IOException {
        String s = read("api/AccountingController.java");
        int at = s.indexOf("@PutMapping(\"/journal-entries/{id}\")");
        assertTrue(at > 0);
        assertTrue(s.indexOf("@PreAuthorize(\"hasAuthority('ACCOUNTING_MANAGE')\")", at) - at < 60);
        assertTrue(s.indexOf("@Valid @RequestBody CreateJournalEntryRequest req", at) - at < 600);
    }
}
