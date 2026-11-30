package za.co.handyflow.platform.invoicing.application.internal;

import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class BranchTest {

    private static final UUID A = UUID.randomUUID(), B = UUID.randomUUID();

    @Test void codes() {
        assertEquals("JHB", BranchRules.cleanCode(" jhb "));
        assertNull(BranchRules.codeProblem("JHB"));
        assertNull(BranchRules.codeProblem("C1"));
        assertNotNull(BranchRules.codeProblem(""));
        assertNotNull(BranchRules.codeProblem("TOOLONGCODE"));
        assertNotNull(BranchRules.codeProblem("J-B"));
        assertNotNull(BranchRules.codeProblem(null));
    }

    @Test void names() {
        assertNull(BranchRules.nameProblem("Johannesburg"));
        assertNotNull(BranchRules.nameProblem(" "));
        assertNotNull(BranchRules.nameProblem("x".repeat(101)));
    }

    @Test void whoMayUseWhat() {
        assertTrue(BranchRules.mayUse(null, A));
        assertTrue(BranchRules.mayUse(List.of(), null));
        assertTrue(BranchRules.mayUse(List.of(A), A));
        assertFalse(BranchRules.mayUse(List.of(A), B));
        assertFalse(BranchRules.mayUse(List.of(A), null));
    }

    @Test void pickingABranch() {
        assertNull(BranchRules.pickProblem(List.of(), true, true, A));
        assertNotNull(BranchRules.pickProblem(List.of(), false, true, A));
        assertNotNull(BranchRules.pickProblem(List.of(), true, false, A));
        assertNotNull(BranchRules.pickProblem(List.of(B), true, true, A));
        assertNull(BranchRules.pickProblem(List.of(A), true, true, A));
    }

    @Test void wiring() throws Exception {
        String base = "src/main/java/za/co/handyflow/platform/";
        String engine = Files.readString(Path.of(base + "identity/application/internal/TenantNumberingEngine.java"));
        assertTrue(engine.contains("documentType + \"@\" + seriesCode"));
        assertTrue(engine.contains("tenantCode + \"-\" + seriesCode + \"-\" + typeCode"));
        String inv = Files.readString(Path.of(base + "invoicing/application/internal/InvoiceComposeService.java"));
        assertTrue(inv.contains("invoiceNumberGenerator.next(tenantId, branch.code())"));
        assertTrue(inv.contains("branchService.stamp(\"invoices\""));
        assertTrue(Files.readString(Path.of(base + "invoicing/application/internal/QuoteComposeService.java")).contains("quoteNumberGenerator.next(tenantId, branch.code())"));
        String conv = Files.readString(Path.of(base + "invoicing/application/internal/QuoteService.java"));
        assertTrue(conv.contains("invoiceNumberGenerator.next(tenantId, branchCode)"));
        assertTrue(conv.contains("branchService.stamp(\"invoices\", invoice.getId(), tenantId, quoteBranch)"));
        String list = Files.readString(Path.of(base + "invoicing/application/internal/InvoiceListRules.java"));
        assertTrue(list.contains("AND branch_id IN ("));
        String ic = Files.readString(Path.of(base + "invoicing/api/InvoiceController.java"));
        assertTrue(ic.contains("requireAccess(tenantId, TenantContext.getCurrentUserId(), \"invoices\""));
        assertTrue(Files.readString(Path.of(base + "invoicing/api/QuoteController.java")).contains("getQuotesInBranches"));
        assertTrue(Files.readString(Path.of("src/main/resources/db/migration/V1006__branches.sql")).contains("inv_branch_user"));
    }
}
