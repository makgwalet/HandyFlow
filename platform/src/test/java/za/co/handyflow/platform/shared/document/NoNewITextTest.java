package za.co.handyflow.platform.shared.document;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** iText 7 is AGPL and is on its way out. These classes still hold the old look of a document that waits for approval; no other may use it. */
class NoNewITextTest {

    private static final Set<String> WAITING = new TreeSet<>(List.of("ClinicClaimSubmissionPdfService", "ClinicCreditNotePdfService", "ClinicLabSummaryPdfService", "ClinicPatientInvoicePdfService",
            "ClinicStatementOfAccountPdfService", "CustomerProfilePdfService", "EventCloseOutPdfService", "EventTicketPdfService", "ITextDocumentRenderer", "PopiaExportPdfService"));

    @Test void onlyTheClassesThatWaitForApprovalUseIText() throws IOException {
        try (var files = Files.walk(Path.of("src/main/java"))) {
            Set<String> found = files.filter(f -> f.toString().endsWith(".java")).filter(NoNewITextTest::imports)
                    .map(f -> f.getFileName().toString().replace(".java", "")).collect(Collectors.toCollection(TreeSet::new));
            assertEquals(WAITING, found);
        }
    }

    private static boolean imports(Path f) {
        try { return Files.readAllLines(f).stream().anyMatch(l -> l.startsWith("import") && l.contains("com.itextpdf")); }
        catch (IOException e) { throw new java.io.UncheckedIOException(e); }
    }
}
