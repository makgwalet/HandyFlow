package za.co.handyflow.platform.invoicing.api;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BranchAccessPathsTest {

    @Test @DisplayName("Every address about one document is asked about, and lists and reports are not")
    void paths() {
        UUID id = UUID.randomUUID();
        for (String rest : new String[]{"", "/pdf", "/issue", "/payments", "/attachments/" + UUID.randomUUID()}) {
            assertEquals(new BranchAccessWebConfig.Document("invoices", id), BranchAccessWebConfig.documentIn("/api/v1/invoicing/invoices/" + id + rest).orElseThrow());
            assertEquals(new BranchAccessWebConfig.Document("quotes", id), BranchAccessWebConfig.documentIn("/api/v1/invoicing/quotes/" + id + rest).orElseThrow());
        }
        for (String other : new String[]{"/api/v1/invoicing/invoices", "/api/v1/invoicing/invoices/summary", "/api/v1/invoicing/branches/" + id, "/api/v1/invoicing/invoices/" + id + "x", ""})
            assertTrue(BranchAccessWebConfig.documentIn(other).isEmpty(), other);
        assertTrue(BranchAccessWebConfig.documentIn(null).isEmpty());
    }
}
