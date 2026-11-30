package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;
import za.co.handyflow.platform.invoicing.application.internal.StatementBatchRules.Candidate;

import java.math.BigDecimal;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class StatementBatchTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    private static Candidate c(UUID id, String email, boolean out, boolean sent) {
        return new Candidate(id, "Acme", email, new BigDecimal("100.00"), out, sent);
    }

    @Test void decisions() {
        assertEquals("SEND", StatementBatchRules.decide(c(A, "a@acme.co.za", false, false), null));
        assertEquals("NO_EMAIL", StatementBatchRules.decide(c(A, null, false, false), null));
        assertEquals("NO_EMAIL", StatementBatchRules.decide(c(A, "not an email", false, false), null));
        assertEquals("OPTED_OUT", StatementBatchRules.decide(c(A, "a@acme.co.za", true, false), null));
        assertEquals("ALREADY_SENT", StatementBatchRules.decide(c(A, "a@acme.co.za", false, true), null));
        assertEquals("NOT_PICKED", StatementBatchRules.decide(c(A, "a@acme.co.za", false, false), Set.of(B)));
        assertEquals("SEND", StatementBatchRules.decide(c(A, "a@acme.co.za", false, false), Set.of(A)));
        assertEquals("SEND", StatementBatchRules.decide(c(A, "a@acme.co.za", false, false), Set.of()), "an empty pick means everyone");
    }

    @Test void periods() {
        assertEquals(LocalDate.of(2026, 10, 31), StatementBatchRules.defaultPeriodEnd(LocalDate.of(2026, 11, 3)));
        assertEquals(LocalDate.of(2025, 12, 31), StatementBatchRules.defaultPeriodEnd(LocalDate.of(2026, 1, 15)));
        LocalDate today = LocalDate.of(2026, 11, 3);
        assertNull(StatementBatchRules.periodProblem(LocalDate.of(2026, 10, 31), today));
        assertNotNull(StatementBatchRules.periodProblem(LocalDate.of(2026, 11, 4), today));
        assertNotNull(StatementBatchRules.periodProblem(LocalDate.of(2024, 1, 31), today));
        assertNotNull(StatementBatchRules.periodProblem(null, today));
    }

    @Test void tallyAndSubject() {
        var t = StatementBatchRules.tally(List.of("SEND", "SEND", "NO_EMAIL"));
        assertEquals(Integer.valueOf(2), t.get("SEND"));
        assertEquals(Integer.valueOf(1), t.get("NO_EMAIL"));
        assertEquals(Integer.valueOf(0), t.get("OPTED_OUT"));
        assertEquals("Statement of account from Acme as at 2026-10-31", StatementBatchRules.subject("Acme", LocalDate.of(2026, 10, 31)));
    }

    @Test void wiring() throws Exception {
        String root = "src/main/java/za/co/handyflow/platform/invoicing/";
        String svc = Files.readString(Path.of(root + "application/internal/StatementBatchService.java"));
        assertTrue(svc.contains("i.tenant_id = ?"));
        assertTrue(svc.contains("voided_at IS NULL"));
        assertTrue(svc.contains("ON CONFLICT DO NOTHING"));
        assertTrue(svc.contains("allowedBranchIds"));
        assertTrue(svc.contains("optedOut"));
        assertTrue(svc.contains("MAX_PER_RUN"));
        String ctl = Files.readString(Path.of(root + "api/StatementBatchController.java"));
        assertEquals(2, ctl.split("INVOICE_SEND", -1).length - 1);
        String mig = Files.readString(Path.of("src/main/resources/db/migration/V1009__statement_batch.sql"));
        assertTrue(mig.contains("PRIMARY KEY (tenant_id, customer_id, period_to)"));
        assertTrue(Files.readString(Path.of(root + "application/internal/InvoiceEmails.java")).contains("statement(String company"));
        assertTrue(Files.readString(Path.of("src/main/java/za/co/handyflow/platform/invoicing/application/internal/StatementBatchService.java")).contains("\"CUSTOMER\""));
    }
}
