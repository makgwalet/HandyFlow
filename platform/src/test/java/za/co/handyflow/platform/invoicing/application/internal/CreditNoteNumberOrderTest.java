package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

/** Source scan: a refused credit note must not use up a number, and credit by lines goes through the same checks. */
class CreditNoteNumberOrderTest {
    private static String read(String rel) throws Exception {
        return Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/" + rel));
    }

    @Test void theNumberIsTakenAfterTheTooMuchCheck() throws Exception {
        String s = read("application/internal/CreditNoteService.java");
        int check = s.indexOf("ReceiptRules.creditNoteProblem(");
        int number = s.indexOf("numberGenerator.next(tenantId)");
        assertTrue(check > 0 && number > 0);
        assertTrue(check < number, "check at " + check + ", number at " + number);
        assertEquals(1, s.split("numberGenerator.next\\(", -1).length - 1);
    }

    @Test void linesAndAmountsShareTheSameCheck() throws Exception {
        String s = read("application/internal/CreditNoteService.java");
        assertTrue(s.contains("CreditNoteLineRules.fromLines("));
        assertTrue(s.contains("CreditNote.amounts(req.amount(), vatRate)"));
        assertEquals(1, s.split("ReceiptRules.creditNoteProblem\\(", -1).length - 1);
    }

    @Test void theRequestAcceptsLinesAndNoLongerDemandsAnAmount() throws Exception {
        String r = read("dto/CreateCreditNoteRequest.java");
        assertTrue(r.contains("List<LineRef> lines"));
        assertFalse(r.contains("@NotNull @DecimalMin(\"0.01\") BigDecimal amount"));
        assertTrue(r.contains("public CreateCreditNoteRequest(String reason, String description, BigDecimal amount, BigDecimal vatRate)"));
    }

    @Test void theEntityUsesOneSetOfSums() throws Exception {
        String e = read("domain/model/CreditNote.java");
        assertTrue(e.contains("public static BigDecimal[] amounts("));
        assertTrue(e.contains("createWithVat("));
    }
}
